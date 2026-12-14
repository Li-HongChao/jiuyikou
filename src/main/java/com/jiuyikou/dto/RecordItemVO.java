package com.jiuyikou.dto;

import com.jiuyikou.entity.DietItem;
import lombok.Data;

/**
 * 饮食明细视图对象
 */
@Data
public class RecordItemVO {

    private Long id;
    private Long foodId;
    private String foodName;
    private Integer weightG;
    private Integer kcal;
    private Integer sortOrder;

    /** db = 按食材库算的；est = 该食材未入库，热量为估算 */
    private String kcalSource;

    public static RecordItemVO from(DietItem item) {
        RecordItemVO vo = new RecordItemVO();
        vo.setId(item.getId());
        vo.setFoodId(item.getFoodId());
        vo.setFoodName(item.getFoodName());
        vo.setWeightG(item.getWeightG());
        vo.setKcal(item.getKcal());
        vo.setSortOrder(item.getSortOrder());
        vo.setKcalSource(item.getKcalSource());
        return vo;
    }
}
