package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.PasswordEditDTO;
import com.sky.entity.Employee;
import com.sky.exception.AccountNotFoundException;
import com.sky.exception.PasswordEditFailedException;
import com.sky.exception.PasswordErrorException;
import com.sky.mapper.EmployeeMapper;
import com.sky.utils.PasswordHasher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** An employee changes their own password from the merchant portal. */
@ExtendWith(MockitoExtension.class)
class EmployeePasswordEditTest {

    private static final long EMPLOYEE = 3L;
    private static final String LEGACY_MD5_OF_123456 = "e10adc3949ba59abbe56e057f20f883e";

    @Mock
    private EmployeeMapper employeeMapper;

    @InjectMocks
    private EmployeeServiceImpl employeeService;

    @BeforeEach
    void signIn() {
        BaseContext.setCurrentId(EMPLOYEE);
    }

    @AfterEach
    void signOut() {
        BaseContext.removeCurrentId();
    }

    @Test
    void theNewPasswordIsStoredAsBcrypt() {
        storedPassword(PasswordHasher.hash("oldpass1"));

        employeeService.editPassword(edit(null, "oldpass1", "newpass2"));

        ArgumentCaptor<Employee> saved = ArgumentCaptor.forClass(Employee.class);
        verify(employeeMapper).update(saved.capture());
        assertEquals(EMPLOYEE, saved.getValue().getId());
        assertTrue(saved.getValue().getPassword().startsWith("$2a$"));
        assertTrue(PasswordHasher.matches("newpass2", saved.getValue().getPassword()));
        assertNull(saved.getValue().getStatus(), "only the password changes");
    }

    @Test
    void anEmpIdInTheRequestCannotChangeAnotherEmployeesPassword() {
        storedPassword(PasswordHasher.hash("oldpass1"));

        employeeService.editPassword(edit(1L, "oldpass1", "newpass2"));

        verify(employeeMapper, never()).getById(1L);
        verify(employeeMapper).update(argThat(e -> Long.valueOf(EMPLOYEE).equals(e.getId())));
    }

    @Test
    void aWrongCurrentPasswordChangesNothing() {
        storedPassword(PasswordHasher.hash("oldpass1"));

        assertThrows(PasswordErrorException.class, () -> employeeService.editPassword(edit(null, "notmine1", "newpass2")));

        verify(employeeMapper, never()).update(any());
    }

    @Test
    void anOldMd5HashStillCountsAsTheCurrentPassword() {
        storedPassword(LEGACY_MD5_OF_123456);

        employeeService.editPassword(edit(null, "123456", "newpass2"));

        verify(employeeMapper).update(argThat(e -> PasswordHasher.matches("newpass2", e.getPassword())));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "has space1", "pass-word1", "twentyonecharacters12"})
    void aNewPasswordOutsideThePortalsRuleIsRefused(String newPassword) {
        storedPassword(PasswordHasher.hash("oldpass1"));

        PasswordEditFailedException e = assertThrows(PasswordEditFailedException.class,
                () -> employeeService.editPassword(edit(null, "oldpass1", newPassword)));

        assertEquals(MessageConstant.NEW_PASSWORD_INVALID, e.getMessage());
        verify(employeeMapper, never()).update(any());
    }

    @Test
    void anUnknownEmployeeIsRefused() {
        when(employeeMapper.getById(EMPLOYEE)).thenReturn(null);

        assertThrows(AccountNotFoundException.class, () -> employeeService.editPassword(edit(null, "oldpass1", "newpass2")));

        verify(employeeMapper, never()).update(any());
    }

    private void storedPassword(String hash) {
        when(employeeMapper.getById(EMPLOYEE)).thenReturn(Employee.builder().id(EMPLOYEE).password(hash).build());
    }

    private static PasswordEditDTO edit(Long empId, String oldPassword, String newPassword) {
        PasswordEditDTO dto = new PasswordEditDTO();
        dto.setEmpId(empId);
        dto.setOldPassword(oldPassword);
        dto.setNewPassword(newPassword);
        return dto;
    }
}
