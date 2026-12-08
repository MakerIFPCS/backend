package com.maker.website.machines.maintenance.dtos;

import com.maker.website.machines.enums.MachineStatusENUM;

public record ResolveMaintenanceReportDTO(
        String adminNotes,
        MachineStatusENUM nextMachineStatus
) {
}
