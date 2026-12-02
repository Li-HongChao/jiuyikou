package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.RecordCreateReq;
import com.jiuyikou.dto.RecordSummaryVO;
import com.jiuyikou.dto.RecordUpdateReq;
import com.jiuyikou.dto.RecordVO;
import com.jiuyikou.service.IRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 饮食记录接口（软需 4.2 饮食记录模块 P0）
 *
 * 说明：本模块需要登录（Sa-Token 默认拦截 /api/v1/**）。
 */
@Tag(name = "饮食记录", description = "增 / 删 / 改 / 查 / 日汇总")
@RestController
@RequestMapping("/api/v1/record")
@RequiredArgsConstructor
public class RecordController {

    private final IRecordService recordService;

    @Operation(summary = "新增饮食记录（含明细，总热量后端求和）")
    @PostMapping
    public Result<RecordVO> create(@Valid @RequestBody RecordCreateReq req) {
        return Result.ok(recordService.create(UserContext.userId(), req));
    }

    @Operation(summary = "编辑饮食记录（整条替换明细；日期不可改）")
    @PutMapping("/{id}")
    public Result<RecordVO> update(@PathVariable Long id, @Valid @RequestBody RecordUpdateReq req) {
        return Result.ok(recordService.update(UserContext.userId(), id, req));
    }

    @Operation(summary = "删除饮食记录（逻辑删除）")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        recordService.delete(UserContext.userId(), id);
        return Result.ok();
    }

    @Operation(summary = "按日期查询饮食记录（不传默认今天）")
    @GetMapping
    public Result<List<RecordVO>> list(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(recordService.listByDate(UserContext.userId(), date));
    }

    @Operation(summary = "当日汇总（总摄入 / 目标 / 剩余 / 运动抵扣后 / 进度）")
    @GetMapping("/summary")
    public Result<RecordSummaryVO> summary(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(recordService.summary(UserContext.userId(), date));
    }
}
