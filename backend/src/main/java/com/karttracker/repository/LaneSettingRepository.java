package com.karttracker.repository;

import com.karttracker.model.LaneSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface LaneSettingRepository extends JpaRepository<LaneSetting, Long> {

    List<LaneSetting> findAllByOrderBySortOrderAsc();

    List<LaneSetting> findByAccountIdOrderBySortOrderAsc(String accountId);

    void deleteByAccountId(String accountId);
}
