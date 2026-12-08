package com.maker.website.machines.maintenance;

import com.maker.website.machines.maintenance.dtos.CreateMaintenanceReportDTO;
import com.maker.website.machines.maintenance.dtos.MaintenanceReportResponseDTO;
import com.maker.website.machines.maintenance.dtos.ResolveMaintenanceReportDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/machines")
@RequiredArgsConstructor
public class MaintenanceReportController {

    private final MaintenanceReportService maintenanceReportService;

    @PostMapping("/{machineId}/reports")
    public ResponseEntity<MaintenanceReportResponseDTO> createReport(
            @PathVariable Long machineId,
            @RequestBody CreateMaintenanceReportDTO dto,
            Authentication authentication
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(maintenanceReportService.createReport(machineId, (Long) authentication.getPrincipal(), dto));
    }

    @GetMapping("/reports")
    public ResponseEntity<List<MaintenanceReportResponseDTO>> getAllReports() {
        return ResponseEntity.ok(maintenanceReportService.getAllReports());
    }

    @PatchMapping("/reports/{reportId}/maintenance")
    public ResponseEntity<MaintenanceReportResponseDTO> putMachineInMaintenance(
            @PathVariable Long reportId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(maintenanceReportService.putMachineInMaintenance(
                reportId, (Long) authentication.getPrincipal()));
    }

    @PatchMapping("/reports/{reportId}/resolve")
    public ResponseEntity<MaintenanceReportResponseDTO> resolveReport(
            @PathVariable Long reportId,
            @RequestBody(required = false) ResolveMaintenanceReportDTO dto,
            Authentication authentication
    ) {
        return ResponseEntity.ok(maintenanceReportService.resolveReport(
                reportId, (Long) authentication.getPrincipal(), dto));
    }
}
