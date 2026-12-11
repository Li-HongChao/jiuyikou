package com.jiuyikou.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 勾选 / 取消勾选购物项 */
@Data
public class ShoppingItemUpdateReq {

    @NotNull(message = "bought 不能为空")
    private Boolean bought;
}