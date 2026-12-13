package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 食材条目（拍照识别 / 菜品明细共用） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiItemVO {

    private String name;

    /** 克重 */
    private Integer grams;

    private Integer kcal;

    /**
     * 热量来源：db = 用 t_food 每 100g 热量乘克重算的；ai = 库里没匹配上、模型估的。
     * 菜品明细场景（match-by-dish）为 null，因为那里的热量本来就来自库。
     */
    private String kcalSource;

    /**
     * 匹配到的食材 ID（公共食材或本人个人食材）。
     *
     * 为什么必须带出来：饮食记录的明细只收 foodId + weightG，热量由后端按库算。
     * 识别/搭配结果如果只有名字，前端还得自己猜名字、猜不到就建脏数据——
     * 这里匹配的时候本来就已经拿到 Food 了，直接透传最省事，也避免同名不同食物的歧义。
     * 为空表示库里确实没有这种食物（kcalSource=ai），前端应引导用户确认而不是静默新建。
     */
    private Long foodId;

    /** 保留 3 参构造：菜品明细那条链路不需要 kcalSource，不想为了加字段改一堆调用点 */
    public AiItemVO(String name, Integer grams, Integer kcal) {
        this(name, grams, kcal, null, null);
    }
}