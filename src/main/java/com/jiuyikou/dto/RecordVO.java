package com.jiuyikou.dto;

import com.jiuyikou.entity.DietItem;
import com.jiuyikou.entity.DietRecord;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 饮食记录视图对象（含明细）
 */
@Data
public class RecordVO {

    private Long id;
    private LocalDate recordDate;
    private LocalTime recordTime;
    private String mealType;
    private String snackTag;
    private String name;
    private Integer totalKcal;
    private List<RecordItemVO> items;

    /** 餐食图（本图床地址），没拍图时为 null */
    private String imageUrl;

    /** 由实体 + 明细组装视图对象 */
    public static RecordVO from(DietRecord record, List<DietItem> items) {
        RecordVO vo = new RecordVO();
        vo.setId(record.getId());
        vo.setRecordDate(record.getRecordDate());
        vo.setRecordTime(record.getRecordTime());
        vo.setMealType(record.getMealType());
        vo.setSnackTag(record.getSnackTag());
        vo.setName(record.getName());
        vo.setTotalKcal(record.getTotalKcal());
        vo.setImageUrl(record.getImageUrl());
        vo.setItems(items == null ? List.of() : items.stream().map(RecordItemVO::from).toList());
        return vo;
    }
}
