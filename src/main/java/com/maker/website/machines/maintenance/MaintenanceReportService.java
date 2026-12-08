package com.maker.website.machines.maintenance;

import com.maker.website.machines.MachineEntity;
import com.maker.website.machines.MachineRepository;
import com.maker.website.machines.enums.MachineStatusENUM;
import com.maker.website.machines.maintenance.dtos.CreateMaintenanceReportDTO;
import com.maker.website.machines.maintenance.dtos.MaintenanceReportResponseDTO;
import com.maker.website.machines.maintenance.dtos.ResolveMaintenanceReportDTO;
import com.maker.website.reports.ReportAuditService;
import com.maker.website.users.UserEntity;
import com.maker.website.users.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MaintenanceReportService {

    private static final int MAX_DESCRIPTION_LENGTH = 1000;
    private static final int MAX_ADMIN_NOTES_LENGTH = 500;

    private final MaintenanceReportRepository maintenanceReportRepository;
    private final MachineRepository machineRepository;
    private final UserService userService;
    private final ReportAuditService reportAuditService;

    @Transactional
    public MaintenanceReportResponseDTO createReport(Long machineId, Long reporterId, CreateMaintenanceReportDTO dto) {
        if (dto == null || dto.description() == null || dto.description().isBlank()) {
            throw new IllegalArgumentException("A description of the issue is required.");
        }
        String trimmedDescription = dto.description().trim();
        if (trimmedDescription.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("The description must contain at most 1000 characters.");
        }

        MachineEntity machine = machineRepository.findById(machineId)
                .orElseThrow(() -> new IllegalArgumentException("Machine not found."));
        UserEntity reporter = userService.findActiveUserById(reporterId);

        MaintenanceReportEntity report = new MaintenanceReportEntity();
        report.setMachine(machine);
        report.setReporter(reporter);
        report.setDescription(trimmedDescription);
        report.setSeverity(dto.severity() != null ? dto.severity() : MaintenanceSeverityENUM.MEDIUM);
        report.setStatus(MaintenanceReportStatusENUM.OPEN);

        MaintenanceReportEntity saved = maintenanceReportRepository.save(report);
        reportAuditService.record(
                "MAQUINA",
                "Problema reportado",
                machine.getName(),
                reporterId,
                "Urgência: " + saved.getSeverity().name() + " · " + trimmedDescription
        );
        return new MaintenanceReportResponseDTO(saved);
    }

    @Transactional(readOnly = true)
    public List<MaintenanceReportResponseDTO> getAllReports() {
        return maintenanceReportRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(MaintenanceReportResponseDTO::new)
                .toList();
    }

    @Transactional
    public MaintenanceReportResponseDTO putMachineInMaintenance(Long reportId, Long adminId) {
        MaintenanceReportEntity report = maintenanceReportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException("Maintenance report not found."));
        if (report.getStatus() == MaintenanceReportStatusENUM.RESOLVED) {
            throw new IllegalArgumentException("Resolved maintenance reports cannot be moved to maintenance.");
        }

        MachineEntity machine = report.getMachine();
        machine.setStatus(MachineStatusENUM.MAINTENANCE);
        machine.setUpdatedAt(LocalDateTime.now());
        machineRepository.save(machine);

        report.setStatus(MaintenanceReportStatusENUM.IN_MAINTENANCE);
        MaintenanceReportEntity saved = maintenanceReportRepository.save(report);

        reportAuditService.record(
                "MAQUINA",
                "Máquina colocada em manutenção",
                machine.getName(),
                adminId,
                "Ocorrência #" + report.getId()
        );
        return new MaintenanceReportResponseDTO(saved);
    }

    @Transactional
    public MaintenanceReportResponseDTO resolveReport(Long reportId, Long adminId, ResolveMaintenanceReportDTO dto) {
        MaintenanceReportEntity report = maintenanceReportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException("Maintenance report not found."));
        if (report.getStatus() == MaintenanceReportStatusENUM.RESOLVED) {
            throw new IllegalArgumentException("This maintenance report is already resolved.");
        }

        String adminNotes = dto == null || dto.adminNotes() == null || dto.adminNotes().isBlank()
                ? null
                : dto.adminNotes().trim();
        if (adminNotes != null && adminNotes.length() > MAX_ADMIN_NOTES_LENGTH) {
            throw new IllegalArgumentException("Admin notes must contain at most 500 characters.");
        }

        UserEntity admin = userService.findActiveUserById(adminId);
        report.setStatus(MaintenanceReportStatusENUM.RESOLVED);
        report.setResolvedAt(LocalDateTime.now());
        report.setResolvedBy(admin);
        report.setAdminNotes(adminNotes);

        MaintenanceReportEntity saved = maintenanceReportRepository.save(report);

        MachineEntity machine = report.getMachine();
        long remainingOpenReports = maintenanceReportRepository.countByMachineIdAndStatusNot(
                machine.getId(),
                MaintenanceReportStatusENUM.RESOLVED
        );

        if (machine.getStatus() == MachineStatusENUM.MAINTENANCE && remainingOpenReports == 0) {
            MachineStatusENUM nextStatus = dto != null && dto.nextMachineStatus() != null
                    ? dto.nextMachineStatus()
                    : MachineStatusENUM.AVAILABLE;
            machine.setStatus(nextStatus);
            machine.setUpdatedAt(LocalDateTime.now());
            machineRepository.save(machine);
        }

        reportAuditService.record(
                "MAQUINA",
                "Ocorrência de manutenção resolvida",
                machine.getName(),
                adminId,
                "Ocorrência #" + report.getId()
        );
        return new MaintenanceReportResponseDTO(saved);
    }
}
