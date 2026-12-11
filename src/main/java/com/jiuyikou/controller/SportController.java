package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.SportCreateReq;
import com.jiuyikou.dto.SportLibVO;
import com.jiuyikou.dto.SportRecordVO;
import com.jiuyikou.dto.SportUpdateReq;
import com.jiuyikou.service.ISportService;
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
 * 运动记录接口
 *
 * 与饮食记录对称：/diet 那套是 /record，这里是 /sport。
 * 消耗热量一律后端按 MET 公式算，前端只传项目 + 时长。
 */
@Tag(name = "运动", description = "运动字典 / 运动记录增删改查")
@RestController
@RequestMapping("/api/v1/sport")
@RequiredArgsConstructor
public class SportController {

    private final ISportService sportService;

    @Operation(summary = "运动字典（预置 MET 值）")
    @GetMapping("/lib")
    public Result<List<SportLibVO>> lib() {
        return Result.ok(sportService.listLib());
    }

    @Operation(summary = "按日期查询运动记录（不传默认今天）")
    @GetMapping
    public Result<List<SportRecordVO>> list(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(sportService.listByDate(UserContext.userId(), date));
    }

    @Operation(summary = "新增运动记录（消耗后端计算）")
    @PostMapping
    public Result<SportRecordVO> create(@Valid @RequestBody SportCreateReq req) {
        return Result.ok(sportService.create(UserContext.userId(), req));
    }

    @Operation(summary = "编辑运动记录（日期不可改，换项目自动重算）")
    @PutMapping("/{id}")
    public Result<SportRecordVO> update(@PathVariable Long id, @Valid @RequestBody SportUpdateReq req) {
        return Result.ok(sportService.update(UserContext.userId(), id, req));
    }

    @Operation(summary = "删除运动记录（逻辑删除）")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        sportService.delete(UserContext.userId(), id);
        return Result.ok();
    }
}