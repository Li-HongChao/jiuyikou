package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.FoodPersonalCreateReq;
import com.jiuyikou.dto.FoodPersonalUpdateReq;
import com.jiuyikou.dto.FoodVO;
import com.jiuyikou.dto.PageResult;
import com.jiuyikou.service.IFoodService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 食物库接口
 *
 * 鉴权：公共食物的 GET 查询放行；个人食材相关接口（/food/my、POST /food/personal）需要登录。
 */
@Tag(name = "食物库", description = "公共食物列表 / 详情 / 个人食材")
@RestController
@RequestMapping("/api/v1/food")
@RequiredArgsConstructor
public class FoodController {

    private final IFoodService foodService;

    @Operation(summary = "公共食物列表（分类可选 + 名称搜索 + 分页）")
    @GetMapping("/list")
    public Result<PageResult<FoodVO>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(foodService.list(category, keyword, page, size));
    }

    @Operation(summary = "食物详情")
    @GetMapping("/{id}")
    public Result<FoodVO> detail(@PathVariable Long id) {
        return Result.ok(foodService.detail(id));
    }

    @Operation(summary = "创建个人食材（同名已存在时直接返回）")
    @PostMapping("/personal")
    public Result<FoodVO> createPersonal(@Valid @RequestBody FoodPersonalCreateReq req) {
        return Result.ok(foodService.createPersonal(UserContext.userId(), req));
    }

    @Operation(summary = "我的个人食材列表")
    @GetMapping("/my")
    public Result<List<FoodVO>> my() {
        return Result.ok(foodService.listMy(UserContext.userId()));
    }

    @Operation(summary = "修改个人食材（仅本人，部分更新）")
    @PutMapping("/{id}")
    public Result<FoodVO> updatePersonal(@PathVariable Long id,
                                        @Valid @RequestBody FoodPersonalUpdateReq req) {
        return Result.ok(foodService.updatePersonal(UserContext.userId(), id, req));
    }

    @Operation(summary = "删除个人食材（仅本人，软删除）")
    @DeleteMapping("/{id}")
    public Result<Void> deletePersonal(@PathVariable Long id) {
        foodService.deletePersonal(UserContext.userId(), id);
        return Result.ok();
    }
}
