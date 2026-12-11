package com.jiuyikou.service;

import com.jiuyikou.dto.SportCreateReq;
import com.jiuyikou.dto.SportLibVO;
import com.jiuyikou.dto.SportRecordVO;
import com.jiuyikou.dto.SportUpdateReq;

import java.time.LocalDate;
import java.util.List;

/** 运动记录服务 */
public interface ISportService {

    /** 运动字典（8 项预置 MET） */
    List<SportLibVO> listLib();

    /** 按日期查询运动记录 */
    List<SportRecordVO> listByDate(Long userId, LocalDate date);

    /** 新增 */
    SportRecordVO create(Long userId, SportCreateReq req);

    /** 编辑（日期不可改） */
    SportRecordVO update(Long userId, Long id, SportUpdateReq req);

    /** 删除（逻辑删除） */
    void delete(Long userId, Long id);
}