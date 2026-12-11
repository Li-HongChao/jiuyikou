package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.ShoppingCreateReq;
import com.jiuyikou.dto.ShoppingGroupVO;
import com.jiuyikou.dto.ShoppingItemUpdateReq;
import com.jiuyikou.dto.ShoppingItemVO;
import com.jiuyikou.dto.ShoppingListVO;
import com.jiuyikou.service.IShoppingService;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * 购物清单接口
 *
 * 纯采购职能：与饮食记录完全解耦，不做「买完自动记账」。
 */
@Tag(name = "购物清单", description = "整菜加入 / 勾选已买 / 删除")
@RestController
@RequestMapping("/api/v1/shopping")
@RequiredArgsConstructor
public class ShoppingController {

    private final IShoppingService shoppingService;

    @Operation(summary = "购物清单列表（按加入日期倒序）")
    @GetMapping
    public Result<ShoppingListVO> list() {
        return Result.ok(new ShoppingListVO(shoppingService.list(UserContext.userId())));
    }

    @Operation(summary = "加入整菜（同名重复返回 40900）")
    @PostMapping
    public Result<ShoppingGroupVO> create(@Valid @RequestBody ShoppingCreateReq req) {
        return Result.ok(shoppingService.create(UserContext.userId(), req));
    }

    @Operation(summary = "标记已买 / 取消已买")
    @PutMapping("/{id}/items/{itemId}")
    public Result<ShoppingItemVO> updateItem(@PathVariable Long id,
                                             @PathVariable Long itemId,
                                             @Valid @RequestBody ShoppingItemUpdateReq req) {
        return Result.ok(shoppingService.updateItem(UserContext.userId(), id, itemId, req.getBought()));
    }

    @Operation(summary = "删除整条清单")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        shoppingService.delete(UserContext.userId(), id);
        return Result.ok();
    }
}