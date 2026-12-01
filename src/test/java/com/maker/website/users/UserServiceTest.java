package com.maker.website.users;

import com.maker.website.reports.ReportAuditService;
import com.maker.website.users.dtos.CreateUserDTO;
import com.maker.website.users.dtos.UpdateUserDTO;
import com.maker.website.users.enums.UserRoleENUM;
import com.maker.website.users.enums.UserStatusENUM;
import com.maker.website.users.enums.UserTypeENUM;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.security.access.AccessDeniedException;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock ReportAuditService reportAuditService;
    @Mock EmailVerificationService emailVerificationService;
    @InjectMocks UserService userService;

    @Test
    void createsPendingAccountAndRequestsEmailVerification() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password")).thenReturn("encoded-password");
        when(userRepository.save(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            user.setId(9L);
            return user;
        });

        var response = userService.createUser(new CreateUserDTO(
                "Teste",
                "password",
                "  User@Example.com ",
                null
        ));

        assertEquals(9L, response.id());
        assertEquals("user@example.com", response.email());
        assertEquals(UserStatusENUM.PENDING_VERIFICATION, response.status());
        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(emailVerificationService).sendVerification(userCaptor.capture());
        assertEquals(UserStatusENUM.PENDING_VERIFICATION, userCaptor.getValue().getStatus());
        assertEquals("user@example.com", userCaptor.getValue().getEmail());
    }

    @Test
    void doesNotAllowPendingAccountToAuthenticate() {
        UserEntity user = new UserEntity();
        user.setId(9L);
        user.setEmail("user@example.com");
        user.setPassword("encoded-password");
        user.setStatus(UserStatusENUM.PENDING_VERIFICATION);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "encoded-password")).thenReturn(true);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> userService.authenticate(" USER@example.com ", "password")
        );

        assertEquals("Confirme seu e-mail pelo link enviado antes de entrar.", exception.getMessage());
        verifyNoInteractions(emailVerificationService);
    }

    @Test
    void listsActiveUsers() {
        UserEntity active = activeUser(9L, UserRoleENUM.USER);
        when(userRepository.findAllByStatus(UserStatusENUM.ACTIVE)).thenReturn(List.of(active));

        var users = userService.getAllUsers();

        assertEquals(1, users.size());
        assertEquals(9L, users.get(0).id());
    }

    @Test
    void allowsOwnerOrAdminToReadUserAndDeniesOtherUsers() {
        UserEntity owner = activeUser(9L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(9L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(owner));

        assertEquals(9L, userService.getUserById(9L, 9L).id());

        UserEntity admin = activeUser(1L, UserRoleENUM.ADMIN);
        when(userRepository.findByIdAndStatus(1L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(admin));
        assertEquals(9L, userService.getUserById(9L, 1L).id());

        UserEntity other = activeUser(12L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(12L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(other));
        assertThrows(AccessDeniedException.class, () -> userService.getUserById(9L, 12L));
    }

    @Test
    void rejectsMissingOrDuplicateRegistrationData() {
        assertThrows(IllegalArgumentException.class, () -> userService.createUser(null));
        assertThrows(IllegalArgumentException.class,
                () -> userService.createUser(new CreateUserDTO("Name", "pass", " ", null)));

        when(userRepository.existsByEmailIgnoreCase("taken@example.com")).thenReturn(true);
        assertThrows(IllegalArgumentException.class,
                () -> userService.createUser(new CreateUserDTO("Name", "pass", "taken@example.com", null)));

        when(userRepository.existsByEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(userRepository.existsByCpf("123")).thenReturn(true);
        assertThrows(IllegalArgumentException.class,
                () -> userService.createUser(new CreateUserDTO("Name", "pass", "new@example.com", "123")));
        verifyNoInteractions(passwordEncoder, emailVerificationService, reportAuditService);
    }

    @Test
    void updatesAllProfileFieldsForOwner() {
        UserEntity user = activeUser(9L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(9L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailIgnoreCase("updated@example.com")).thenReturn(false);
        when(userRepository.existsByCpf("456")).thenReturn(false);
        when(passwordEncoder.encode("new-password")).thenReturn("encoded-new-password");
        when(userRepository.save(user)).thenReturn(user);
        LocalDate birthDate = LocalDate.of(2000, 4, 3);

        var result = userService.updateUser(9L, new UpdateUserDTO(
                "Updated", "new-password", "updated@example.com", "+5511999999999",
                "456", UserTypeENUM.SERVIDOR, birthDate), 9L);

        assertEquals("Updated", result.name());
        assertEquals("updated@example.com", result.email());
        assertEquals("456", result.cpf());
        assertEquals("encoded-new-password", user.getPassword());
        assertEquals(UserTypeENUM.SERVIDOR, result.type());
        assertEquals(birthDate, result.birthDate());
        verify(reportAuditService).record("USUÁRIO", "Perfil atualizado", "Updated", 9L, "ID do usuário: 9");
    }

    @Test
    void allowsNoOpProfileUpdateAndRejectsUnauthorizedUpdate() {
        UserEntity owner = activeUser(9L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(9L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(owner));
        when(userRepository.save(owner)).thenReturn(owner);
        userService.updateUser(9L, new UpdateUserDTO(null, null, null, null, null, null, null), 9L);

        UserEntity other = activeUser(12L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(12L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(other));
        assertThrows(AccessDeniedException.class,
                () -> userService.updateUser(9L, new UpdateUserDTO(null, null, null, null, null, null, null), 12L));
    }

    @Test
    void deletesOnlyOwnedUserAndPromotesOnlyForAdmin() {
        UserEntity owner = activeUser(9L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(9L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(owner));
        when(userRepository.save(owner)).thenReturn(owner);
        userService.deleteUser(9L, 9L);
        assertEquals(UserStatusENUM.DELETED, owner.getStatus());

        UserEntity admin = activeUser(1L, UserRoleENUM.ADMIN);
        UserEntity toPromote = activeUser(12L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(1L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(admin));
        when(userRepository.findByIdAndStatus(12L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(toPromote));
        when(userRepository.save(toPromote)).thenReturn(toPromote);

        var promoted = userService.promoteUserToAdmin(12L, 1L);

        assertEquals(UserRoleENUM.ADMIN, promoted.role());
        verify(reportAuditService).record(
                "USUÁRIO", "Acesso de administrador concedido", toPromote.getName(),
                1L, "Conta: " + toPromote.getEmail());
    }

    @Test
    void rejectsUnauthorizedDeletionAndInvalidAdminPromotions() {
        UserEntity other = activeUser(12L, UserRoleENUM.USER);
        when(userRepository.findByIdAndStatus(12L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(other));
        assertThrows(AccessDeniedException.class, () -> userService.deleteUser(9L, 12L));
        assertThrows(AccessDeniedException.class, () -> userService.promoteUserToAdmin(9L, 12L));

        UserEntity admin = activeUser(1L, UserRoleENUM.ADMIN);
        when(userRepository.findByIdAndStatus(1L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(admin));
        assertThrows(IllegalArgumentException.class, () -> userService.promoteUserToAdmin(1L, 1L));
        verify(userRepository, never()).save(any());
    }

    @Test
    void authenticatesActiveUsersAndRejectsWrongPasswordOrDeletedUsers() {
        UserEntity user = activeUser(9L, UserRoleENUM.USER);
        user.setPassword("encoded-password");
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "encoded-password")).thenReturn(true);

        assertEquals(user, userService.authenticate(" USER@example.com ", "password"));

        when(passwordEncoder.matches("wrong", "encoded-password")).thenReturn(false);
        assertThrows(IllegalArgumentException.class,
                () -> userService.authenticate("user@example.com", "wrong"));

        user.setStatus(UserStatusENUM.DELETED);
        assertThrows(IllegalArgumentException.class,
                () -> userService.authenticate("user@example.com", "password"));
        assertThrows(IllegalArgumentException.class,
                () -> userService.authenticate("missing@example.com", "password"));
    }

    @Test
    void requiresActiveUsersForLookupsAndRejectsDuplicatePromotions() {
        assertThrows(IllegalArgumentException.class, () -> userService.findActiveUserById(55L));
        UserEntity admin = activeUser(1L, UserRoleENUM.ADMIN);
        UserEntity existingAdmin = activeUser(9L, UserRoleENUM.ADMIN);
        when(userRepository.findByIdAndStatus(1L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(admin));
        when(userRepository.findByIdAndStatus(9L, UserStatusENUM.ACTIVE)).thenReturn(Optional.of(existingAdmin));

        assertThrows(IllegalArgumentException.class, () -> userService.promoteUserToAdmin(9L, 1L));
        verify(userRepository, never()).save(any());
    }

    private UserEntity activeUser(Long id, UserRoleENUM role) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setName("User " + id);
        user.setEmail("user" + id + "@example.test");
        user.setPassword("stored-password");
        user.setRole(role);
        user.setStatus(UserStatusENUM.ACTIVE);
        return user;
    }
}
