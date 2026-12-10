package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.constant.PasswordConstant;
import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.dto.EmployeeDTO;
import com.sky.dto.EmployeeLoginDTO;
import com.sky.dto.EmployeePageQueryDTO;
import com.sky.dto.PasswordEditDTO;
import com.sky.entity.Employee;
import com.sky.exception.AccountLockedException;
import com.sky.exception.AccountNotFoundException;
import com.sky.exception.PasswordEditFailedException;
import com.sky.exception.PasswordErrorException;
import com.sky.mapper.EmployeeMapper;
import com.sky.result.PageResult;
import com.sky.service.EmployeeService;
import com.sky.utils.PasswordHasher;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class EmployeeServiceImpl implements EmployeeService {

    /** 6 to 20 letters or digits, the rule the merchant portal's password form shows. */
    private static final Pattern NEW_PASSWORD = Pattern.compile("[0-9A-Za-z]{6,20}");

    @Autowired
    private EmployeeMapper employeeMapper;

    public Employee login(EmployeeLoginDTO employeeLoginDTO) {
        String username = employeeLoginDTO.getUsername();
        String password = employeeLoginDTO.getPassword();


        Employee employee = employeeMapper.getByUsername(username);


        if (employee == null) {

            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }


        if (!PasswordHasher.matches(password, employee.getPassword())) {

            throw new PasswordErrorException(MessageConstant.PASSWORD_ERROR);
        }
        // The password was just verified, so an old MD5 hash can be replaced with BCrypt now.
        if (PasswordHasher.needsRehash(employee.getPassword())) {
            employeeMapper.updatePassword(employee.getId(), PasswordHasher.hash(password));
        }

        if (employee.getStatus() == StatusConstant.DISABLE) {

            throw new AccountLockedException(MessageConstant.ACCOUNT_LOCKED);
        }


        return employee;
    }

    public void save(EmployeeDTO employeeDTO) {
        Employee employee = new Employee();


        BeanUtils.copyProperties(employeeDTO, employee);


        employee.setStatus(StatusConstant.ENABLE);


        employee.setPassword(PasswordHasher.hash(PasswordConstant.DEFAULT_PASSWORD));


        //employee.setCreateTime(LocalDateTime.now());
        //employee.setUpdateTime(LocalDateTime.now());


        //employee.setCreateUser(BaseContext.getCurrentId());
        //employee.setUpdateUser(BaseContext.getCurrentId());

        employeeMapper.insert(employee);
    }

    public PageResult pageQuery(EmployeePageQueryDTO employeePageQueryDTO) {
        // select * from employee limit 0,10

        PageHelper.startPage(employeePageQueryDTO.getPage(), employeePageQueryDTO.getPageSize());

        Page<Employee> page = employeeMapper.pageQuery(employeePageQueryDTO);

        long total = page.getTotal();
        List<Employee> records = page.getResult();

        return new PageResult(total, records);
    }

    public void startOrStop(Integer status, Long id) {
        // update employee set status = ? where id = ?

        /*Employee employee = new Employee();
        employee.setStatus(status);
        employee.setId(id);*/

        Employee employee = Employee.builder()
                .status(status)
                .id(id)
                .build();

        employeeMapper.update(employee);
    }

    public Employee getById(Long id) {
        Employee employee = employeeMapper.getById(id);
        employee.setPassword("****");
        return employee;
    }

    public void update(EmployeeDTO employeeDTO) {
        Employee employee = new Employee();
        BeanUtils.copyProperties(employeeDTO, employee);

        //employee.setUpdateTime(LocalDateTime.now());
        //employee.setUpdateUser(BaseContext.getCurrentId());

        employeeMapper.update(employee);
    }

    public void editPassword(PasswordEditDTO passwordEditDTO) {
        // Always the signed-in employee: an empId in the request body is ignored.
        Long empId = BaseContext.getCurrentId();
        Employee employee = employeeMapper.getById(empId);
        if (employee == null) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }

        if (!PasswordHasher.matches(passwordEditDTO.getOldPassword(), employee.getPassword())) {
            throw new PasswordErrorException(MessageConstant.PASSWORD_ERROR);
        }

        String newPassword = passwordEditDTO.getNewPassword();
        if (newPassword == null || !NEW_PASSWORD.matcher(newPassword).matches()) {
            throw new PasswordEditFailedException(MessageConstant.NEW_PASSWORD_INVALID);
        }

        // update() is auto-filled, so update_time and update_user record the change.
        employeeMapper.update(Employee.builder()
                .id(empId)
                .password(PasswordHasher.hash(newPassword))
                .build());
    }
}
