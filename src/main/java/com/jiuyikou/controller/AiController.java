package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.AiChatReq;
import com.jiuyikou.dto.AiChatVO;
import com.jiuyikou.dto.AiScanVO;
import com.jiuyikou.dto.MatchByDishReq;
import com.jiuyikou.dto.MatchByFoodReq;
import com.jiuyikou.dto.MatchDishListVO;
import com.jiuyikou.dto.MatchRecipeListVO;
import com.jiuyikou.service.IAiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI 接口
 *
 * 四个能力里 scan 和 chat 依赖大模型（需要配 AI_API_KEY），
 * 两个 match 走数据库规则检索，没 key 也能用。
 */
@Tag(name = "AI 能力", description = "拍照识别 / 由菜寻餐 / 由餐寻菜 / 问答")
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiController {

    private final IAiService aiService;

    @Operation(summary = "拍照识别（multipart，字段名 file；note 可补充图外信息）")
    @PostMapping(value = "/scan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<AiScanVO> scan(@RequestParam(value = "file", required = false) MultipartFile file,
                                 @RequestParam(required = false, defaultValue = "lunch") String meal,
                                 @RequestParam(required = false) String note) {
        // 故意不写 required=true：缺文件交给 service 抛 40000，而不是让 Spring 抛 500
        return Result.ok(aiService.scan(UserContext.userId(), file, meal, note));
    }

    @Operation(summary = "由菜寻餐：手头食材 → 菜谱")
    @PostMapping("/match-by-food")
    public Result<MatchRecipeListVO> matchByFood(@RequestBody MatchByFoodReq req) {
        return Result.ok(new MatchRecipeListVO(aiService.matchByFood(req)));
    }

    @Operation(summary = "由餐寻菜：菜名 → 食材清单")
    @PostMapping("/match-by-dish")
    public Result<MatchDishListVO> matchByDish(@RequestBody MatchByDishReq req) {
        return Result.ok(new MatchDishListVO(aiService.matchByDish(req == null ? null : req.getKeyword())));
    }

    @Operation(summary = "AI 问答（同步）：默认注入档案与今日数据")
    @PostMapping("/chat")
    public Result<AiChatVO> chat(@RequestBody(required = false) AiChatReq req) {
        // 同样不写 required=true：空 body 交给 service 抛 40000「请输入你想问的问题」
        return Result.ok(aiService.chat(UserContext.userId(), req));
    }
}