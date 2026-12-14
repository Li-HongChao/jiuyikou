#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
按名称抓取「中国食物成分表」查询平台数据。v3

接口: POST https://nlc.chinanutri.cn/fq/FoodInfoQueryAction!queryFoodInfoList.do
      form: categoryOne=0&categoryTwo=0&foodName=<kw>&pageNum=1&field=0&flag=0

返回 list 每项为数组, 索引语义（已与详情页表格逐项比对确认）:
    [0] FCT 记录 ID      [2] 食物名
    [5] 食部 "76%"        [7] 能量 "229kJ"
    [8] 蛋白质 "0.2g"     [9] 脂肪 "0.2g"
    [12] 碳水化合物 "13.5g"

单位: 能量是 kJ, 换算 kcal 需 ÷ 4.184

v3 三级处理链:
  1. CANONICAL  形态/别名归一化（葱花->葱、姜末->姜、郫县豆瓣酱->豆瓣酱）
  2. WHITELIST  标准名 -> (FCT 检索词, FCT 精确条目名)，绕开学名差异
  3. HARDCODE   FCT 无收录的条目，给参考值并标 MANUAL / MANUAL_EST

输出（scripts/etl/out/）:
    fct_raw/<searchword>.json   原始响应缓存
    fct_matched.json            命中条目（含 keyword / canonical / data_source）
    fct_unmatched.json          未命中清单
"""

import argparse
import json
import random
import re
import time
import urllib.parse
import urllib.request
from pathlib import Path

BASE = "https://nlc.chinanutri.cn/fq/FoodInfoQueryAction!queryFoodInfoList.do"
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
HEADERS = {
    "User-Agent": UA,
    "Referer": "https://nlc.chinanutri.cn/fq/",
    "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8",
    "X-Requested-With": "XMLHttpRequest",
}

HERE = Path(__file__).resolve().parent
OUT = HERE / "out"
RAW = OUT / "fct_raw"
KJ_PER_KCAL = 4.184

I_ID, I_NAME, I_EDIBLE, I_ENERGY, I_PROTEIN, I_FAT, I_CARB = 0, 2, 5, 7, 8, 9, 12

# ---------------------------------------------------------------- 1. 归一化
# 同一食材的不同写法/切法，合并成一个标准名（热量相同，避免库里重复）
CANONICAL = {
    # 葱姜蒜
    "葱花": "葱", "葱段": "葱", "葱丝": "葱", "葱末": "葱", "青葱": "葱",
    "香葱": "葱", "小葱": "葱", "细香葱": "葱",
    "姜末": "姜", "姜丝": "姜", "姜片": "姜", "姜蓉": "姜", "姜沫": "姜",
    "生姜": "姜", "老姜": "姜",
    "蒜末": "蒜", "蒜蓉": "蒜", "蒜片": "蒜", "蒜瓣": "蒜", "大蒜": "蒜",
    "香菜叶": "香菜", "香菜末": "香菜",
    # 肉禽
    "鸡腿肉": "鸡腿",
    "猪五花肉": "五花肉", "带皮五花肉": "五花肉",
    "猪肉末": "肉末",
    # 调味料
    "食用盐": "盐", "食盐": "盐", "精盐": "盐",
    "白砂糖": "白糖", "砂糖": "白糖", "糖": "白糖",
    "生粉": "淀粉", "玉米淀粉": "淀粉", "土豆淀粉": "淀粉",
    "白胡椒粉": "胡椒粉", "黑胡椒粉": "胡椒粉",
    "生抽酱油": "生抽", "老抽酱油": "老抽",
    "植物油": "食用油", "油": "食用油", "菜油": "食用油",
    "芝麻油": "香油", "麻油": "香油",
    "耗油": "蚝油",
    "郫县豆瓣酱": "豆瓣酱", "红油豆瓣酱": "豆瓣酱",
    "无盐黄油": "黄油",
    "红辣椒粉": "辣椒粉", "干辣椒面": "辣椒粉", "辣椒面": "辣椒粉",
    "白芝麻": "芝麻", "黑芝麻": "芝麻", "熟白芝麻": "芝麻",
    # 主食/果蔬
    "全脂牛奶": "牛奶", "纯牛奶": "牛奶",
    "低筋面粉": "面粉", "中筋面粉": "面粉", "高筋面粉": "面粉",
    "马铃薯": "土豆",
    "西红柿": "番茄",
    # 醋/辣椒细分
    "香醋": "醋",
    "柠檬汁": "柠檬",
    "小米辣": "小米椒", "红椒": "小米椒",
    # 同一条目异名，合并避免重复入库
    "大白菜": "白菜",
    "可口可乐": "可乐",
    "辣椒": "干辣椒",

    # ---- v3 补充：部位/切法/同义写法（这些原先全部漏映射）----
    "带皮猪五花肉": "五花肉",
    "猪通脊肉": "里脊肉", "牛里脊": "里脊肉",
    "干线椒": "干辣椒", "糍粑辣椒": "干辣椒",
    "羊腩": "羊肉", "牛排": "牛肉", "碎牛肉": "牛肉", "肥牛卷": "牛肉",
    "鸡全翅": "鸡翅", "鸡翅中": "鸡翅", "手枪腿": "鸡腿", "鸡半只": "鸡",
    "无菌鸡蛋": "鸡蛋", "土鸡蛋": "鸡蛋",
    "冷冻去头去皮基围虾": "虾", "鲜虾": "虾", "大虾": "虾", "海虾": "虾",
    "阿根廷红虾": "虾", "基围虾仁": "虾", "虾仁": "虾",
    "黑鳕鱼": "鳕鱼", "鳝丝": "鳝鱼", "黄鳝": "鳝鱼",
    "灯笼椒": "青椒", "甜椒": "青椒", "彩椒": "青椒",
    "荔浦芋头": "芋头", "黄洋葱": "洋葱", "小南瓜": "南瓜",
    "加糖炼乳": "炼乳", "原味酸奶": "酸奶",
    "老豆腐": "北豆腐", "北豆腐": "北豆腐",
    "大排": "排骨", "猪大排片": "排骨",
    "冰块": "水", "碎冰": "水",
    "葱白": "葱", "大葱葱白": "葱", "京葱": "大葱",
    "蒸鱼豉油": "酱油", "海盐": "盐",
    "漓泉啤酒": "啤酒", "青岛啤酒": "啤酒", "燕京啤酒": "啤酒",
    "瓠子": "瓠瓜",
    "烧卖皮": "面粉", "饺子皮": "面粉", "馄饨皮": "面粉",
    "肉馅": "肉末", "猪肉馅": "肉末", "牛肉馅": "牛肉",
    "干红椒": "干辣椒", "干辣椒段": "干辣椒", "辣椒干": "干辣椒",
    "巴斯马蒂香米": "大米", "香米": "大米", "泰国香米": "大米",
    "牛蛙肉块": "牛蛙", "牛蛙腿": "牛蛙",
    "大田螺": "田螺", "田螺肉": "田螺",
    "百味来拿坡里意面酱": "意大利面酱", "拿坡里意面酱": "意大利面酱",
    "意面酱": "意大利面酱", "番茄意面酱": "意大利面酱",
    "马斯卡彭": "马斯卡彭芝士", "马斯卡邦": "马斯卡彭芝士",
    "三文鱼柳": "三文鱼", "三文鱼块": "三文鱼",
}

# ---------------------------------------------------------------- 2. 白名单
# 标准名 -> (FCT 检索词, FCT 精确条目名)
WHITELIST = {
    # 调味料
    "盐": ("盐", "精盐"),
    "白糖": ("白砂糖", "糖（白砂糖）"),
    "冰糖": ("冰糖", "糖（冰糖）"),
    "红糖": ("红糖", "糖（红糖）"),
    "醋": ("醋", "醋(均值)"),
    "白醋": ("白醋", "白醋"),
    "淀粉": ("淀粉", "玉米淀粉"),
    "胡椒粉": ("胡椒粉", "胡椒粉"),
    "生抽": ("生抽", "生抽"),
    "老抽": ("老抽", "老抽"),
    "酱油": ("酱油", "酱油(均值)"),
    "料酒": ("料酒", "料酒"),
    "豆瓣酱": ("豆瓣酱", "豆瓣酱"),
    # 葱姜蒜
    "姜": ("姜", "姜[黄姜](鲜)"),
    "蒜": ("蒜", "大蒜[蒜头](鲜)"),
    "葱": ("葱", "葱(小葱,鲜)"),
    "大葱": ("葱", "大葱"),
    # 油
    "食用油": ("豆油", "豆油"),
    "菜籽油": ("菜籽油", "油（菜籽油)[青油]"),
    "花生油": ("花生油", "花生油"),
    "猪油": ("猪油", "猪油(炼)"),
    "黄油": ("黄油", "黄油"),
    "香油": ("香油", "芝麻油[香油]"),
    "橄榄油": ("橄榄油", "油（橄榄油)"),
    "辣椒油": ("辣椒油", "油（辣椒油)"),
    # 蛋奶主食
    "鸡蛋": ("鸡蛋", "蛋（鸡蛋，均值)"),
    "牛奶": ("牛乳", "乳品（牛乳，均值)"),
    "米饭": ("米饭", "米饭(蒸)(均值)"),
    "面粉": ("小麦粉", "小麦粉(标准粉)"),
    "大米": ("稻米", "稻米(均值)"),
    "糯米": ("糯米", "稻米(糯米)"),
    # 肉
    "鸡胸肉": ("鸡胸", "鸡胸脯肉"),
    "鸡腿": ("鸡腿", "鸡腿"),
    "牛肉": ("牛肉", "牛肉(肥瘦)(均值)"),
    "猪肉": ("猪肉", "猪肉(肥瘦)(均值)"),
    "瘦肉": ("猪肉", "猪肉(瘦)"),
    "肉末": ("猪肉", "猪肉(肥瘦)(均值)"),
    "五花肉": ("猪肉", "猪肉(肋条肉)"),
    "排骨": ("大排", "猪大排"),
    # 蔬果菌
    "土豆": ("土豆", "马铃薯[土豆，洋芋]"),
    "番茄": ("番茄", "番茄[西红柿]"),
    "胡萝卜": ("胡萝卜", "胡萝卜(红)[金笋，丁香萝卜]"),
    "洋葱": ("洋葱", "洋葱[葱头](鲜)"),
    "西兰花": ("西兰花", "西兰花[绿菜花]"),
    "豆腐": ("豆腐", "豆腐(均值)"),
    "青椒": ("辣椒", "辣椒(青，尖)"),
    "豆角": ("豆角", "豆角"),
    "茄子": ("茄子", "茄子(均值)"),
    "白菜": ("白菜", "大白菜(均值)"),
    "黄瓜": ("黄瓜", "黄瓜[胡瓜](鲜)"),
    "玉米": ("玉米", "玉米(鲜)"),
    "香菜": ("香菜", "香菜[芫荽](鲜)"),
    "豆芽": ("豆芽", "黄豆芽"),
    "金针菇": ("金针菇", "金针菇[智力菇](鲜)"),
    "柠檬": ("柠檬", "柠檬"),
    "芝麻": ("芝麻", "芝麻籽(白)"),
    "豆豉": ("豆豉", "五香豆豉"),
    # 其他
    "米酒": ("米酒", "江米酒"),
    "可乐": ("可乐", "可口可乐"),
    "奶油": ("奶油", "乳品（奶油）"),
    # 辣椒细分：干辣椒取干制值 292，鲜小米椒/红椒取小辣椒 38
    "干辣椒": ("辣椒", "辣椒(红，尖，干)"),
    "小米椒": ("辣椒", "辣椒(红，小)"),

    # ---- v3 补充：肉禽（v2 时这些别名全部漏映射，导致主料记 0 kcal）----
    "鸭": ("鸭", "鸭(均值)"),
    "鸭子": ("鸭", "鸭(均值)"),
    "鸭肉": ("鸭", "鸭(均值)"),
    "鲜仔鸭肉": ("鸭", "鸭(均值)"),
    "牛腱": ("牛肉", "牛肉(后腿)"),
    "牛腱子": ("牛肉", "牛肉(后腿)"),
    "牛腱子肉": ("牛肉", "牛肉(后腿)"),
    "里脊肉": ("里脊", "猪肉(里脊)"),
    "猪里脊": ("里脊", "猪肉(里脊)"),
    "猪排骨": ("猪大排", "猪大排"),
    "肋排": ("猪大排", "猪大排"),
    "小排": ("猪大排", "猪大排"),
    "鸡肝": ("鸡肝", "鸡肝"),
    "生鸡肝": ("鸡肝", "鸡肝"),

    # ---- v3 补充：水产 ----
    "鲤鱼": ("鲤鱼", "鲤鱼[鲤拐子]"),
    "鳊鱼": ("鳊鱼", "鳊鱼[鲂鱼，武昌鱼]"),
    "桂鱼": ("鳜鱼", "鳜鱼[桂鱼，花鲫鱼]"),
    "鳜鱼": ("鳜鱼", "鳜鱼[桂鱼，花鲫鱼]"),
    "蟹": ("蟹", "蟹（河蟹）"),
    "螃蟹": ("蟹", "蟹（河蟹）"),
    "肉蟹": ("蟹", "蟹（河蟹）"),
    "虾": ("虾", "虾（基围虾）"),
    "基围虾": ("虾", "虾（基围虾）"),
    "罗氏虾": ("虾", "虾（基围虾）"),
    "小龙虾": ("螯虾", "螯虾"),

    # ---- v3 补充：蔬果 ----
    "白萝卜": ("白萝卜", "白萝卜[莱菔](鲜)"),
    "芹菜": ("芹菜", "芹菜茎"),
    "香芹": ("芹菜", "芹菜茎"),
    "花菜": ("菜花", "菜花[花椰菜]"),
    "玉米粒": ("玉米", "玉米(鲜)"),
    "毛豆": ("毛豆", "毛豆[青豆，菜用大豆](鲜)"),
    "酸菜": ("酸菜", "酸白菜[酸菜]"),
    "东北酸菜": ("酸菜", "酸白菜[酸菜]"),

    # ---- v3 补充：主食与其他 ----
    "冷饭": ("米饭", "米饭(蒸)(均值)"),
    "剩饭": ("米饭", "米饭(蒸)(均值)"),
    "花卷": ("花卷", "花卷"),
    "冷冻花卷": ("花卷", "花卷"),
    "熟猪油": ("猪油", "猪油(炼)"),
    "花椒": ("花椒", "花椒"),
    "青花椒": ("花椒", "花椒"),
    "椰子汁": ("椰子汁饮料", "椰子汁饮料"),
    "瓶装椰子汁": ("椰子汁饮料", "椰子汁饮料"),

    # ---- v3 补充：diag 确认过准确条目名 ----
    "山药": ("山药", "山药[薯蓣，大薯](鲜)"),
    "油麦菜": ("油麦菜", "生菜(牛俐)[油麦菜]"),
    "鳝鱼": ("鳝鱼", "鱼（黄鳝）[鳝鱼]"),
    "芋头": ("芋头", "芋头[芋艿，毛芋]"),
    "鸡翅": ("鸡翅", "鸡翅"),
    "羊肉": ("羊肉", "羊肉(肥瘦)(均值)"),
    "鸡": ("鸡", "鸡(均值)"),
    "炼乳": ("炼乳", "炼乳(甜，罐头)"),
    "鳕鱼": ("鳕鱼", "鳕鱼[鳕狭，明太鱼]"),
    "北豆腐": ("豆腐", "豆腐(北)"),
    "蘑菇": ("蘑菇", "蘑菇(鲜蘑)"),
    "菠菜": ("菠菜", "菠菜[赤根菜](鲜)"),
    "南瓜": ("南瓜", "南瓜[倭瓜，番瓜]"),
    "酸奶": ("酸奶", "乳品（酸奶，均值)"),
    "皮蛋": ("皮蛋", "蛋（松花蛋，鸭蛋)[皮蛋]"),
    "百香果": ("鸡蛋果", "鸡蛋果[百香果]"),
    "啤酒": ("啤酒", "啤酒(均值)"),
    "瓠瓜": ("瓠瓜", "葫芦[长瓜，蒲瓜，瓠瓜]"),
    "牛里脊": ("牛肉", "牛肉(里脊)"),
    "牛腱": ("牛肉", "牛肉(后腿)"),
    "牛腱子": ("牛肉", "牛肉(后腿)"),
    "牛腱子肉": ("牛肉", "牛肉(后腿)"),
    "瓠子": ("瓠瓜", "葫芦[长瓜，蒲瓜，瓠瓜]"),
    "西葫芦": ("西葫芦", "西葫芦"),
}

# ---------------------------------------------------------------- 3. 硬编码
# FCT 未收录，按同类食物参考值给出；data_source 标记来源，便于日后替换
HARDCODE = {
    "水": {
        "fct_id": None, "fct_name": "水", "kcal_per_100g": 0,
        "protein": 0.0, "fat": 0.0, "carb": 0.0, "edible_ratio": 1.0,
        "data_source": "MANUAL", "note": "纯水热量为 0，常识值",
    },
    "蚝油": {
        "fct_id": None, "fct_name": "蚝油(市售)", "kcal_per_100g": 114,
        "protein": 6.0, "fat": 0.0, "carb": 22.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，取市售主流产品营养标签均值",
    },
    "辣椒粉": {
        "fct_id": None, "fct_name": "辣椒粉(估)", "kcal_per_100g": 292,
        "protein": 15.4, "fat": 13.6, "carb": 57.4, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，取「辣椒(红,尖,干)」值",
    },
    "孜然粉": {
        "fct_id": None, "fct_name": "孜然粉(估)", "kcal_per_100g": 375,
        "protein": 17.8, "fat": 22.3, "carb": 44.2, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，孜然籽参考值",
    },
    "桂皮": {
        "fct_id": None, "fct_name": "桂皮(估)", "kcal_per_100g": 199,
        "protein": 4.0, "fat": 1.2, "carb": 75.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，肉桂类参考值",
    },
    "十三香": {
        "fct_id": None, "fct_name": "十三香(估)", "kcal_per_100g": 300,
        "protein": 10.0, "fat": 8.0, "carb": 55.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，混合香辛料参考值",
    },
    "黑胡椒": {
        "fct_id": None, "fct_name": "黑胡椒(估)", "kcal_per_100g": 251,
        "protein": 10.4, "fat": 3.3, "carb": 63.9, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，黑胡椒籽参考值",
    },
    "姜黄粉": {
        "fct_id": None, "fct_name": "姜黄粉(估)", "kcal_per_100g": 312,
        "protein": 9.7, "fat": 3.3, "carb": 67.1, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，姜黄参考值",
    },
    "蒜粉": {
        "fct_id": None, "fct_name": "蒜粉(估)", "kcal_per_100g": 331,
        "protein": 16.6, "fat": 0.7, "carb": 72.7, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，蒜脱水制品参考值",
    },
    "泡打粉": {
        "fct_id": None, "fct_name": "泡打粉(估)", "kcal_per_100g": 53,
        "protein": 0.0, "fat": 0.0, "carb": 13.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "膨松剂，热量可忽略",
    },
    "糯米粉": {
        "fct_id": None, "fct_name": "糯米粉(估)", "kcal_per_100g": 350,
        "protein": 7.3, "fat": 1.0, "carb": 78.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，糯米参考值",
    },
    "牛腩": {
        "fct_id": None, "fct_name": "牛腩(估)", "kcal_per_100g": 332,
        "protein": 17.1, "fat": 29.3, "carb": 0.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，牛肋条肉参考值",
    },
    "羊排": {
        "fct_id": None, "fct_name": "羊排(估)", "kcal_per_100g": 203,
        "protein": 18.5, "fat": 14.5, "carb": 0.0, "edible_ratio": 0.7,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，羊肉(肥瘦)参考值",
    },
    "青菜": {
        "fct_id": None, "fct_name": "青菜(估)", "kcal_per_100g": 15,
        "protein": 1.5, "fat": 0.3, "carb": 2.7, "edible_ratio": 0.9,
        "data_source": "MANUAL_EST", "note": "泛指绿叶菜，取小白菜参考值",
    },
    "瘦肉": {
        # FCT 有「猪肉(瘦)」id=788，但它在检索结果第 2 页，接口第 1 页取不到，故手工指定
        "fct_id": 788, "fct_name": "猪肉(瘦)", "kcal_per_100g": 143,
        "protein": 20.3, "fat": 6.2, "carb": 1.5, "edible_ratio": 1.0,
        "data_source": "CN_FCT", "note": "FCT 猪肉(瘦) id=788，检索分页未命中，手工指定",
    },
    "淡奶油": {
        "fct_id": None, "fct_name": "淡奶油(估)", "kcal_per_100g": 340,
        "protein": 2.1, "fat": 36.0, "carb": 2.8, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，动物性稀奶油(35%脂肪)参考值",
    },

    # ---- v3 补充：FCT 确实未收录，但菜谱高频出现的食材 ----
    "三文鱼": {
        "fct_id": None, "fct_name": "三文鱼(估)", "kcal_per_100g": 142,
        "protein": 20.0, "fat": 6.3, "carb": 0.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，USDA 生大西洋鲑参考值",
    },
    "巴沙鱼": {
        "fct_id": None, "fct_name": "巴沙鱼(估)", "kcal_per_100g": 90,
        "protein": 18.0, "fat": 2.0, "carb": 0.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，淡水鲶鱼类参考值",
    },
    "牛蛙": {
        "fct_id": None, "fct_name": "牛蛙(估)", "kcal_per_100g": 85,
        "protein": 19.0, "fat": 0.5, "carb": 0.0, "edible_ratio": 0.6,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，蛙类瘦肉参考值",
    },
    "田螺": {
        "fct_id": None, "fct_name": "田螺(估)", "kcal_per_100g": 60,
        "protein": 11.0, "fat": 0.6, "carb": 3.0, "edible_ratio": 0.4,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，螺类可食部参考值",
    },
    "翘嘴鱼": {
        "fct_id": None, "fct_name": "翘嘴鱼(估)", "kcal_per_100g": 120,
        "protein": 18.5, "fat": 4.5, "carb": 0.0, "edible_ratio": 0.6,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，淡水鱼均值参考",
    },
    "剑骨鱼": {
        "fct_id": None, "fct_name": "剑骨鱼(估)", "kcal_per_100g": 110,
        "protein": 18.0, "fat": 4.0, "carb": 0.0, "edible_ratio": 0.6,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，淡水鱼均值参考",
    },
    "马斯卡彭芝士": {
        "fct_id": None, "fct_name": "马斯卡彭芝士(估)", "kcal_per_100g": 400,
        "protein": 6.0, "fat": 40.0, "carb": 4.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，意式奶油奶酪参考值",
    },
    "意大利面酱": {
        "fct_id": None, "fct_name": "意大利面酱(估)", "kcal_per_100g": 80,
        "protein": 2.0, "fat": 4.0, "carb": 9.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，番茄基底面酱参考值",
    },
    "粘米粉": {
        "fct_id": None, "fct_name": "粘米粉(估)", "kcal_per_100g": 350,
        "protein": 7.0, "fat": 1.0, "carb": 78.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，大米粉参考值",
    },
    "凉皮": {
        "fct_id": None, "fct_name": "凉皮(估)", "kcal_per_100g": 120,
        "protein": 3.0, "fat": 0.5, "carb": 25.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，淀粉制品熟重参考值",
    },
    "百香果": {
        "fct_id": None, "fct_name": "百香果(估)", "kcal_per_100g": 60,
        "protein": 2.0, "fat": 0.5, "carb": 13.0, "edible_ratio": 0.5,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，西番莲果实参考值",
    },
    "牛肉高汤": {
        "fct_id": None, "fct_name": "牛肉高汤(估)", "kcal_per_100g": 15,
        "protein": 1.5, "fat": 0.5, "carb": 0.5, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，清汤参考值",
    },
    "丁香": {
        "fct_id": None, "fct_name": "丁香(估)", "kcal_per_100g": 250,
        "protein": 6.0, "fat": 13.0, "carb": 60.0, "edible_ratio": 1.0,
        "data_source": "MANUAL_EST", "note": "FCT 无条目，丁香花蕾干制品参考值",
    },
}

for _alias in ["清水", "开水", "温水", "冷水", "热水", "饮用水",
               "凉白开", "白开水", "沸水", "冰水", "纯净水"]:
    CANONICAL[_alias] = "水"


def fetch(word: str, retries: int = 3, page: int = 1):
    body = urllib.parse.urlencode(
        {
            "categoryOne": "0", "categoryTwo": "0", "foodName": word,
            "pageNum": str(page), "field": "0", "flag": "0",
        }
    ).encode("utf-8")
    last = None
    for i in range(retries):
        try:
            req = urllib.request.Request(BASE, data=body, headers=HEADERS)
            with urllib.request.urlopen(req, timeout=25) as r:
                return json.loads(r.read().decode("utf-8"))
        except Exception as e:  # noqa: BLE001
            last = e
            time.sleep(1.5 * (i + 1))
    raise last


def load_page(word: str, page: int = 1):
    """取检索结果的某一页，带磁盘缓存。返回 (rows, 是否新请求)。

    FCT 每页 8 条，常用食材（鸡、鸭、猪肉）的「均值」条目常落在第 2 页，
    只查首页会漏，故白名单匹配允许翻到第 3 页。
    """
    cache = RAW / (f"{word}.json" if page == 1 else f"{word}.p{page}.json")
    if cache.exists():
        try:
            data = json.loads(cache.read_text(encoding="utf-8"))
            return ((data.get("list") or []) if isinstance(data, dict) else []), False
        except Exception:  # noqa: BLE001
            pass
    data = fetch(word, page=page)
    cache.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    return ((data.get("list") or []) if isinstance(data, dict) else []), True


def find_target(search_word: str, target: str, first_rows, max_page: int = 3):
    """在检索结果里找精确条目，首页没有就继续翻页。返回 (row, 新增请求数)。"""
    hit = next((r for r in first_rows if r[I_NAME] == target), None)
    new_req = 0
    page = 1
    while hit is None and page < max_page:
        page += 1
        try:
            rows, fresh = load_page(search_word, page)
        except Exception:  # noqa: BLE001
            break
        new_req += 1 if fresh else 0
        if fresh:
            time.sleep(0.35)
        if not rows:
            break
        hit = next((r for r in rows if r[I_NAME] == target), None)
    return hit, new_req


def to_float(s):
    if not s:
        return None
    s = str(s).strip()
    if s in ("—", "-", "", "Tr", "tr"):
        return None
    m = re.search(r"(\d+(?:\.\d+)?)", s)
    return float(m.group(1)) if m else None


def to_ratio(s):
    v = to_float(s)
    return None if v is None else round(v / 100.0, 3)


def strip_paren(s: str) -> str:
    s = re.sub(r"（[^（）]*）", "", s)
    s = re.sub(r"\([^()]*\)", "", s)
    return s.strip()


def build(row):
    kj = to_float(row[I_ENERGY])
    return {
        "fct_id": row[I_ID],
        "fct_name": row[I_NAME],
        "kcal_per_100g": round(kj / KJ_PER_KCAL) if kj is not None else None,
        "protein": to_float(row[I_PROTEIN]),
        "fat": to_float(row[I_FAT]),
        "carb": to_float(row[I_CARB]),
        "edible_ratio": to_ratio(row[I_EDIBLE]),
        "data_source": "CN_FCT",
    }


def pick(keyword: str, rows):
    """只保留 精确 / 前缀(关键词占名称一半以上)。返回 (row, level)。"""
    for r in rows:
        if strip_paren(r[I_NAME]).replace(" ", "") == keyword:
            return r, "exact"
    cands = []
    for r in rows:
        base = strip_paren(r[I_NAME]).replace(" ", "")
        if base.startswith(keyword) and len(keyword) / max(1, len(base)) >= 0.5:
            cands.append((len(base), 0 if "均值" in r[I_NAME] else 1, r))
    if cands:
        cands.sort(key=lambda x: (x[0], x[1]))
        return cands[0][2], "prefix"
    return None, None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--sleep", type=float, default=0.35)
    args = ap.parse_args()

    foods = json.loads((OUT / "foods.json").read_text(encoding="utf-8"))
    names = list(foods.keys())
    if args.limit:
        names = names[: args.limit]

    RAW.mkdir(parents=True, exist_ok=True)
    matched, unmatched = [], []
    new_requests = 0

    for i, name in enumerate(names, 1):
        canon = CANONICAL.get(name, name)

        # 1) 硬编码
        if canon in HARDCODE:
            rec = dict(HARDCODE[canon])
            rec["keyword"] = name
            rec["canonical"] = canon
            rec["match_level"] = "hardcode"
            matched.append(rec)
            continue

        # 2) 白名单
        search_word, target = WHITELIST.get(canon, (canon, None))

        try:
            rows, fresh = load_page(search_word)
        except Exception as e:  # noqa: BLE001
            unmatched.append({"keyword": name, "canonical": canon,
                              "reason": f"request_failed: {e}"})
            time.sleep(args.sleep)
            continue
        if fresh:
            new_requests += 1

        if target:
            hit, extra = find_target(search_word, target, rows)
            new_requests += extra
            fresh = fresh or extra > 0
            if hit is None:
                unmatched.append({
                    "keyword": name, "canonical": canon,
                    "reason": f"whitelist_miss:{target}",
                    "candidates": [r[I_NAME] for r in rows[:8]],
                })
                if fresh:
                    time.sleep(args.sleep)
                continue
            rec = build(hit)
            rec["keyword"] = name
            rec["canonical"] = canon
            rec["match_level"] = "whitelist"
            matched.append(rec)
        else:
            row, level = pick(canon, rows)
            page = 1
            while row is None and page < 3:
                page += 1
                try:
                    more, fresh2 = load_page(search_word, page)
                except Exception:  # noqa: BLE001
                    break
                if fresh2:
                    new_requests += 1
                    fresh = True
                    time.sleep(args.sleep)
                if not more:
                    break
                row, level = pick(canon, more)
            if row is None:
                unmatched.append({
                    "keyword": name, "canonical": canon, "reason": "no_match",
                    "candidates": [r[I_NAME] for r in rows[:8]],
                })
            else:
                rec = build(row)
                rec["keyword"] = name
                rec["canonical"] = canon
                rec["match_level"] = level
                matched.append(rec)

        if i % 50 == 0:
            print(f"[{i}/{len(names)}] matched={len(matched)} "
                  f"unmatched={len(unmatched)} new_req={new_requests}", flush=True)
        if fresh:
            time.sleep(args.sleep + random.random() * 0.15)

    (OUT / "fct_matched.json").write_text(
        json.dumps(matched, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    (OUT / "fct_unmatched.json").write_text(
        json.dumps(unmatched, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    print("=" * 46)
    print(f"总计     : {len(names)}")
    print(f"命中     : {len(matched)}")
    print(f"未命中   : {len(unmatched)}")
    print(f"新增请求 : {new_requests}")
    lv = {}
    for m in matched:
        lv[m["match_level"]] = lv.get(m["match_level"], 0) + 1
    print(f"匹配质量 : {lv}")


if __name__ == "__main__":
    main()
