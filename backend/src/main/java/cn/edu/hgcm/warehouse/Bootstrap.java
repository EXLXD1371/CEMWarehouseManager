package cn.edu.hgcm.warehouse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class Bootstrap implements ApplicationRunner {
    private final Employees employees;
    private final PasswordEncoder encoder;
    private final String password;

    Bootstrap(Employees employees, PasswordEncoder encoder, @Value("${app.bootstrap-password}") String password) {
        this.employees = employees;
        this.encoder = encoder;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (employees.existsById("LinXiudeng")) return;
        if (password.length() < 10 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("首次启动请通过本地 BOOTSTRAP_PASSWORD 配置 10～72 字节的超管初始密码");
        }
        Employee employee = new Employee();
        employee.id = "LinXiudeng";
        employee.name = "超级管理员";
        employee.passwordHash = encoder.encode(password);
        employee.role = "SUPER_ADMIN";
        employee.canOperate = true;
        employees.save(employee);
    }
}
