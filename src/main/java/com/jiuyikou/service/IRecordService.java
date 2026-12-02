package com.jiuyikou.service;

import com.jiuyikou.dto.RecordCreateReq;
import com.jiuyikou.dto.RecordSummaryVO;
import com.jiuyikou.dto.RecordUpdateReq;
import com.jiuyikou.dto.RecordVO;

import java.time.LocalDate;
import java.util.List;

/**
 * 饮食记录服务（软需 4.2 饮食记录模块）
 */
public interface IRecordService {

    /** 新增一条饮食记录（含明细） */
    RecordVO create(Long userId, RecordCreateReq req);

    /** 编辑一条饮食记录（整条替换明细；不允许修改日期） */
    RecordVO update(Long userId, Long id, RecordUpdateReq req);

    /** 删除一条饮食记录（逻辑删除） */
    void delete(Long userId, Long id);

    /** 查询某天全部饮食记录（含明细） */
    List<RecordVO> listByDate(Long userId, LocalDate date);

    /** 当日饮食汇总（摄入 / 目标 / 剩余 / 抵扣后 / 进度） */
    RecordSummaryVO summary(Long userId, LocalDate date);
}
