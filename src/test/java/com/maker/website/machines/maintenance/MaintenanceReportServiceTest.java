package com.maker.website.machines.maintenance;

import com.maker.website.machines.MachineEntity;
import com.maker.website.machines.MachineRepository;
import com.maker.website.machines.enums.MachineStatusENUM;
import com.maker.website.machines.maintenance.dtos.CreateMaintenanceReportDTO;
import com.maker.website.machines.maintenance.dtos.ResolveMaintenanceReportDTO;
import com.maker.website.reports.ReportAuditService;
import com.maker.website.users.UserEntity;
import com.maker.website.users.UserService;
import com.maker.website.users.enums.UserRoleENUM;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MaintenanceReportServiceTest {

    @Mock MaintenanceReportRepository maintenanceReportRepository;
    @Mock MachineRepository machineRepository;
    @Mock UserService userService;
    @Mock ReportAuditService reportAuditService;
    @InjectMocks MaintenanceReportService maintenanceReportService;

    @Test
    void createsReportAndValidatesDescription() {
        assertThrows(IllegalArgumentException.class, () ->
                maintenanceReportService.createReport(1L, 10L, new CreateMaintenanceReportDTO("   ", MaintenanceSeverityENUM.HIGH)));

        MachineEntity machine = machine(1L, MachineStatusENUM.AVAILABLE);
        UserEntity reporter = user(10L, UserRoleENUM.USER);
        when(machineRepository.findById(1L)).thenReturn(Optional.of(machine));
        when(userService.findActiveUserById(10L)).thenReturn(reporter);
        when(maintenanceReportRepository.save(any())).thenAnswer(invocation -> {
            MaintenanceReportEntity entity = invocation.getArgument(0);
            entity.setId(50L);
            return entity;
        });

        var response = maintenanceReportService.createReport(
                1L, 10L, new CreateMaintenanceReportDTO("Bico entupido", MaintenanceSeverityENUM.HIGH));

        assertEquals(50L, response.id());
        assertEquals(MaintenanceReportStatusENUM.OPEN, response.status());
        assertEquals(MaintenanceSeverityENUM.HIGH, response.severity());
        assertEquals("Bico entupido", response.description());
        verify(reportAuditService).record(eq("MAQUINA"), eq("Problema reportado"), eq("Prusa i3"), eq(10L), anyString());
    }

    @Test
    void putsMachineInMaintenanceAndResolvesRestoringAvailability() {
        MachineEntity machine = machine(2L, MachineStatusENUM.AVAILABLE);
        UserEntity reporter = user(10L, UserRoleENUM.USER);
        UserEntity admin = user(99L, UserRoleENUM.ADMIN);

        MaintenanceReportEntity report = new MaintenanceReportEntity();
        report.setId(7L);
        report.setMachine(machine);
        report.setReporter(reporter);
        report.setDescription("Eixo X travando");
        report.setSeverity(MaintenanceSeverityENUM.MEDIUM);
        report.setStatus(MaintenanceReportStatusENUM.OPEN);

        when(maintenanceReportRepository.findById(7L)).thenReturn(Optional.of(report));
        when(maintenanceReportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(machineRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var inMaintenance = maintenanceReportService.putMachineInMaintenance(7L, 99L);
        assertEquals(MaintenanceReportStatusENUM.IN_MAINTENANCE, inMaintenance.status());
        assertEquals(MachineStatusENUM.MAINTENANCE, machine.getStatus());

        when(userService.findActiveUserById(99L)).thenReturn(admin);
        when(maintenanceReportRepository.countByMachineIdAndStatusNot(2L, MaintenanceReportStatusENUM.RESOLVED))
                .thenReturn(0L);

        var resolved = maintenanceReportService.resolveReport(
                7L, 99L, new ResolveMaintenanceReportDTO("Eixo lubrificado", null));

        assertEquals(MaintenanceReportStatusENUM.RESOLVED, resolved.status());
        assertEquals(MachineStatusENUM.AVAILABLE, machine.getStatus());
        assertEquals("Eixo lubrificado", resolved.adminNotes());
        assertNotNull(resolved.resolvedAt());
    }

    private MachineEntity machine(Long id, MachineStatusENUM status) {
        MachineEntity machine = new MachineEntity();
        machine.setId(id);
        machine.setName("Prusa i3");
        machine.setCode("#M001");
        machine.setStatus(status);
        return machine;
    }

    private UserEntity user(Long id, UserRoleENUM role) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setName("User " + id);
        user.setEmail("user" + id + "@example.test");
        user.setRole(role);
        return user;
    }
}
