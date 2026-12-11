package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.ShoppingCreateReq;
import com.jiuyikou.dto.ShoppingGroupVO;
import com.jiuyikou.dto.ShoppingItemVO;
import com.jiuyikou.entity.ShoppingGroup;
import com.jiuyikou.entity.ShoppingItem;
import com.jiuyikou.mapper.ShoppingGroupMapper;
import com.jiuyikou.mapper.ShoppingItemMapper;
import com.jiuyikou.service.IShoppingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 购物清单实现
 *
 * 设计取舍：
 * 1. 表里没有 is_deleted，删除是物理删除（先删明细再删组），清单本来就是一次性采购列表，不需要留痕；
 * 2. 同名判重按「用户 + 清单名」，不做大小写/空格归一化——用户能看到自己写了什么，比智能归并更可预期；
 * 3. 明细的 name/grams/kcal 存快照，食材库后续变更不影响已生成的清单。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShoppingServiceImpl implements IShoppingService {

    private final ShoppingGroupMapper shoppingGroupMapper;
    private final ShoppingItemMapper shoppingItemMapper;

    @Override
    public List<ShoppingGroupVO> list(Long userId) {
        List<ShoppingGroup> groups = shoppingGroupMapper.selectList(new LambdaQueryWrapper<ShoppingGroup>()
                .eq(ShoppingGroup::getUserId, userId)
                .orderByDesc(ShoppingGroup::getAddedDate)
                .orderByDesc(ShoppingGroup::getId));
        if (groups.isEmpty()) {
            return List.of();
        }

        List<Long> ids = groups.stream().map(ShoppingGroup::getId).toList();
        List<ShoppingItem> items = shoppingItemMapper.selectList(new LambdaQueryWrapper<ShoppingItem>()
                .in(ShoppingItem::getGroupId, ids)
                .orderByAsc(ShoppingItem::getSortOrder)
                .orderByAsc(ShoppingItem::getId));
        Map<Long, List<ShoppingItemVO>> grouped = items.stream()
                .collect(Collectors.groupingBy(ShoppingItem::getGroupId,
                        Collectors.mapping(ShoppingItemVO::from, Collectors.toList())));

        return groups.stream()
                .map(g -> ShoppingGroupVO.from(g, grouped.getOrDefault(g.getId(), List.of())))
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ShoppingGroupVO create(Long userId, ShoppingCreateReq req) {
        boolean exists = shoppingGroupMapper.exists(new LambdaQueryWrapper<ShoppingGroup>()
                .eq(ShoppingGroup::getUserId, userId)
                .eq(ShoppingGroup::getListName, req.getName()));
        if (exists) {
            throw new BizException(ErrorCode.CONFLICT, "已在购物清单中");
        }

        ShoppingGroup group = new ShoppingGroup();
        group.setUserId(userId);
        group.setListName(req.getName());
        group.setSourceDishId(req.getSourceDishId());
        group.setAddedDate(LocalDate.now());
        shoppingGroupMapper.insert(group);

        for (int i = 0; i < req.getItems().size(); i++) {
            ShoppingCreateReq.Item it = req.getItems().get(i);
            ShoppingItem item = new ShoppingItem();
            item.setGroupId(group.getId());
            item.setFoodId(it.getFoodId());
            item.setFoodName(it.getName());
            item.setWeightG(it.getGrams() == null ? 0 : it.getGrams());
            item.setKcal(it.getKcal() == null ? 0 : it.getKcal());
            item.setBought(0);
            item.setSortOrder(i + 1);
            shoppingItemMapper.insert(item);
        }

        log.info("[shopping] 新增清单 id={} userId={} items={}", group.getId(), userId, req.getItems().size());
        return ShoppingGroupVO.from(group,
                listItems(group.getId()).stream().map(ShoppingItemVO::from).toList());
    }

    @Override
    public ShoppingItemVO updateItem(Long userId, Long groupId, Long itemId, boolean bought) {
        requireOwnGroup(userId, groupId);
        ShoppingItem item = shoppingItemMapper.selectById(itemId);
        if (item == null || !item.getGroupId().equals(groupId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "清单项不存在");
        }
        item.setBought(bought ? 1 : 0);
        shoppingItemMapper.updateById(item);
        return ShoppingItemVO.from(item);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId, Long groupId) {
        requireOwnGroup(userId, groupId);
        shoppingItemMapper.delete(new LambdaQueryWrapper<ShoppingItem>()
                .eq(ShoppingItem::getGroupId, groupId));
        shoppingGroupMapper.deleteById(groupId);
        log.info("[shopping] 删除清单 id={} userId={}", groupId, userId);
    }

    // ---------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------

    private ShoppingGroup requireOwnGroup(Long userId, Long groupId) {
        ShoppingGroup group = shoppingGroupMapper.selectById(groupId);
        if (group == null || !group.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "购物清单不存在");
        }
        return group;
    }

    private List<ShoppingItem> listItems(Long groupId) {
        return shoppingItemMapper.selectList(new LambdaQueryWrapper<ShoppingItem>()
                .eq(ShoppingItem::getGroupId, groupId)
                .orderByAsc(ShoppingItem::getSortOrder)
                .orderByAsc(ShoppingItem::getId));
    }
}