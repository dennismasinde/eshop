package io.maddennis;

import io.maddennis.auth.AdminAccessService;
import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminAccountRepository;
import io.maddennis.auth.AdminRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminAccessServiceTest {

    private AdminAccountRepository admins;
    private AdminAccessService service;
    private AdminAccount boss;

    private static AdminAccount acct(long id, String email, AdminRole role) {
        AdminAccount a = new AdminAccount(email, role);
        ReflectionTestUtils.setField(a, "id", id);
        return a;
    }

    @BeforeEach
    void setUp() {
        admins = mock(AdminAccountRepository.class);
        service = new AdminAccessService(admins, "owner@shop.co.ke");
        boss = acct(1, "boss@shop.co.ke", AdminRole.SUPER_ADMIN);
    }

    @Test
    void changesAnotherAdminsRole() {
        AdminAccount t = acct(2, "t@shop.co.ke", AdminRole.CASHIER);
        when(admins.findById(2L)).thenReturn(Optional.of(t));
        service.changeRole(boss, 2L, AdminRole.PRODUCT_MANAGER);
        assertEquals(AdminRole.PRODUCT_MANAGER, t.getRole());
    }

    @Test
    void cannotChangeOwnRoleOrDisableOrDeleteSelf() {
        when(admins.findById(1L)).thenReturn(Optional.of(boss));
        assertThrows(IllegalArgumentException.class, () -> service.changeRole(boss, 1L, AdminRole.ADMIN));
        assertThrows(IllegalArgumentException.class, () -> service.setEnabled(boss, 1L, false));
        assertThrows(IllegalArgumentException.class, () -> service.delete(boss, 1L));
        verify(admins, never()).delete(any());
    }

    @Test
    void lastSuperAdminCannotBeDemotedDisabledOrDeleted() {
        AdminAccount other = acct(2, "other@shop.co.ke", AdminRole.SUPER_ADMIN);
        when(admins.findById(2L)).thenReturn(Optional.of(other));
        when(admins.countByRoleAndEnabledTrueAndIdNot(AdminRole.SUPER_ADMIN, 2L)).thenReturn(0L);
        assertThrows(IllegalStateException.class, () -> service.changeRole(boss, 2L, AdminRole.ADMIN));
        assertThrows(IllegalStateException.class, () -> service.setEnabled(boss, 2L, false));
        assertThrows(IllegalStateException.class, () -> service.delete(boss, 2L));
        assertEquals(AdminRole.SUPER_ADMIN, other.getRole());
        verify(admins, never()).delete(any());
    }

    @Test
    void superAdminCanBeDeletedWhenAnotherRemains() {
        AdminAccount other = acct(2, "other@shop.co.ke", AdminRole.SUPER_ADMIN);
        when(admins.findById(2L)).thenReturn(Optional.of(other));
        when(admins.countByRoleAndEnabledTrueAndIdNot(AdminRole.SUPER_ADMIN, 2L)).thenReturn(1L);
        service.delete(boss, 2L);
        verify(admins).delete(other);
    }

    @Test
    void accountsListedInConfigurationCannotBeDeleted() {
        AdminAccount owner = acct(3, "owner@shop.co.ke", AdminRole.ADMIN);
        when(admins.findById(3L)).thenReturn(Optional.of(owner));
        assertThrows(IllegalStateException.class, () -> service.delete(boss, 3L));
        verify(admins, never()).delete(any());
    }

    @Test
    void deletesOrdinaryAdmin() {
        AdminAccount t = acct(4, "t@shop.co.ke", AdminRole.CASHIER);
        when(admins.findById(4L)).thenReturn(Optional.of(t));
        service.delete(boss, 4L);
        verify(admins).delete(t);
    }

    @Test
    void onlyEnabledSuperAdminsMayManageAdmins() {
        AdminAccount admin = acct(5, "a@shop.co.ke", AdminRole.ADMIN);
        AdminAccount off = acct(6, "off@shop.co.ke", AdminRole.SUPER_ADMIN);
        off.setEnabled(false);
        assertThrows(SecurityException.class, () -> service.changeRole(admin, 2L, AdminRole.CASHIER));
        assertThrows(SecurityException.class, () -> service.delete(off, 2L));
        assertThrows(SecurityException.class, () -> service.invite(admin, "x@y.com", AdminRole.CASHIER));
        assertThrows(SecurityException.class, () -> service.setEnabled(null, 2L, false));
    }
}
