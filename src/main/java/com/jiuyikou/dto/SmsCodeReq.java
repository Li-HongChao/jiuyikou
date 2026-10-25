package com.jiuyikou.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 发送短信验证码请求
 */
@Data
public class SmsCodeReq {

    @NotBlank(message = "phone 必填")
    private String phone;
}
