package com.maker.website.machines.maintenance.dtos;

import com.maker.website.machines.maintenance.MaintenanceSeverityENUM;

public record CreateMaintenanceReportDTO(
        String description,
        MaintenanceSeverityENUM severity
) {
}
