package com.karttracker.repository;

import com.karttracker.model.Entitlement;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EntitlementRepository extends JpaRepository<Entitlement, String> {}
