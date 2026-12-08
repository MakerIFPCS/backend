package com.maker.website.machines.maintenance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MaintenanceReportRepository extends JpaRepository<MaintenanceReportEntity, Long> {
    List<MaintenanceReportEntity> findAllByOrderByCreatedAtDesc();

    long countByMachineIdAndStatusNot(Long machineId, MaintenanceReportStatusENUM status);
}
