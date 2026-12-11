package com.jiuyikou.service;

import com.jiuyikou.dto.AiChatReq;
import com.jiuyikou.dto.AiChatVO;
import com.jiuyikou.dto.AiScanVO;
import com.jiuyikou.dto.MatchByFoodReq;
import com.jiuyikou.dto.MatchDishVO;
import com.jiuyikou.dto.MatchRecipeVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** AI 四个能力：拍照识别 / 由菜寻餐 / 由餐寻菜 / 问答 */
public interface IAiService {

    /** 拍照识别（依赖多模态模型，失败抛 AI_UNAVAILABLE）；note 是用户补充的图外信息，如「每格 120ml」 */
    AiScanVO scan(Long userId, MultipartFile file, String meal, String note);

    /** 问答（同步）：注入用户档案与当日数据，失败抛 AI_UNAVAILABLE */
    AiChatVO chat(Long userId, AiChatReq req);

    /** 由菜寻餐：手头食材 → 菜谱（规则检索，不依赖模型） */
    List<MatchRecipeVO> matchByFood(MatchByFoodReq req);

    /** 由餐寻菜：菜名 → 食材清单（规则检索，不依赖模型） */
    List<MatchDishVO> matchByDish(String keyword);
}