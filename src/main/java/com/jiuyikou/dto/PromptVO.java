package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * AI 提示词响应
 *
 * key = 场景 code（home / record / trend / body / scan / match / shopping / profile）
 * value = 一句话提示（< 100 字）
 *
 * 前端约定：拿不到文案就整个插槽隐藏，不占位、不报错。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PromptVO {

    private Map<String, String> scenes;
}