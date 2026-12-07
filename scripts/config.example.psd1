@{
    # Copy to .local/config.psd1, then fill credentials locally. Never commit that file.
    JAVA_HOME = 'D:/Programming/IDE/IntelliJ IDEA 2025.3.1.1/jbr'
    DB_URL = 'jdbc:mysql://127.0.0.1:3306/warehouse_manager_v2?connectionTimeZone=Asia/Shanghai&characterEncoding=UTF-8'
    DB_USER = 'warehouse_app'
    DB_PASSWORD = ''
    BOOTSTRAP_PASSWORD = ''
    BACKEND_PORT = '9131'
    FRONTEND_PORT = '9132'
    DEPLOY_PORT = '9132'
    # TEST_DB_URL must refer to a separate database whose name ends with _test.
    TEST_DB_URL = ''
    TEST_DB_USER = ''
    TEST_DB_PASSWORD = ''
}
