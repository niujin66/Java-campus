package com.csu.loop.mapper;

import com.csu.loop.entity.Item;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ItemAuditMapper {
    List<Item> listPending(@Param("campus") String campus);

    int decidePending(@Param("id") Long id, @Param("status") int status);

    List<Item> listDecided(@Param("ids") List<Long> ids);
}
