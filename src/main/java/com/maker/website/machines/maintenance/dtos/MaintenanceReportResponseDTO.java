package com.maker.website.machines.maintenance.dtos;

import com.maker.website.machines.enums.MachineStatusENUM;
import com.maker.website.machines.maintenance.MaintenanceReportEntity;
import com.maker.website.machines.maintenance.MaintenanceReportStatusENUM;
import com.maker.website.machines.maintenance.MaintenanceSeverityENUM;

import java.time.LocalDateTime;

public record MaintenanceReportResponseDTO(
        Long id,
        Long machineId,
        String machineName,
        String machineCode,
        MachineStatusENUM machineStatus,
        String reporterName,
        String reporterEmail,
        String description,
        MaintenanceSeverityENUM severity,
        MaintenanceReportStatusENUM status,
        String adminNotes,
        LocalDateTime resolvedAt,
        String resolvedByName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public MaintenanceReportResponseDTO(MaintenanceReportEntity entity) {
        this(
                entity.getId(),
                entity.getMachine().getId(),
                entity.getMachine().getName(),
                entity.getMachine().getCode(),
                entity.getMachine().getStatus(),
                entity.getReporter().getName(),
                entity.getReporter().getEmail(),
                entity.getDescription(),
                entity.getSeverity(),
                entity.getStatus(),
                entity.getAdminNotes(),
                entity.getResolvedAt(),
                entity.getResolvedBy() == null ? null : entity.getResolvedBy().getName(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
