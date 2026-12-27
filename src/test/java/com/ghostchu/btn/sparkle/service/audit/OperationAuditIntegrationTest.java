package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.autoconfig.FlywayMigrationConfig;
import com.ghostchu.btn.sparkle.controller.admin.AdminOperationAuditController;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Outcome;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Query;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Role;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_ALLOW_DESTRUCTIVE", matches = "true")
class OperationAuditIntegrationTest {
    private final String baseUrl = System.getenv("SPARKLE_FLYWAY_TEST_URL");
    private final String username = System.getenv().getOrDefault("SPARKLE_FLYWAY_TEST_USER", "postgres");
    private final String password = System.getenv().getOrDefault("SPARKLE_FLYWAY_TEST_PASSWORD", "");
    private String database;
    private JdbcTemplate root;
    private JdbcTemplate sql;
    private DataSourceTransactionManager transactionManager;
    private OperationAuditStore audit;

    @BeforeEach
    void migrate() throws Exception {
        assertTrue(baseUrl.matches("jdbc:postgresql://[^/]+/[^?]*test[^?]*"), "Use a dedicated test database");
        root = new JdbcTemplate(new DriverManagerDataSource(baseUrl, username, password));
        database = "sparkle_operation_audit_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        root.execute("CREATE DATABASE " + database);
        var dataSource = new DriverManagerDataSource(baseUrl.substring(0, baseUrl.lastIndexOf('/') + 1) + database,
                username, password);
        var flyway = Flyway.configure().dataSource(dataSource);
        new FlywayMigrationConfig(new MockEnvironment()).sparkleFlywayConfigurationCustomizer().customize(flyway);
        flyway.load().migrate();
        sql = new JdbcTemplate(dataSource);
        sql.update("""
                INSERT INTO "user" (id, avatar, email, nickname, register_at, last_login_at)
                VALUES (101, '', 'actor@example.invalid', 'Actor', now(), now()),
                       (102, '', 'target@example.invalid', 'Target', now(), now())
                """);
        transactionManager = new DataSourceTransactionManager(dataSource);
        var configuration = new org.apache.ibatis.session.Configuration(new org.apache.ibatis.mapping.Environment(
                "operation-audit", new org.mybatis.spring.transaction.SpringManagedTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.getTypeHandlerRegistry().register(UUID.class, com.ghostchu.btn.sparkle.converter.UuidTypeHandler.class);
        try (var input = getClass().getClassLoader().getResourceAsStream("mapper/OperationAuditMapper.xml")) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(
                    input, configuration, "mapper/OperationAuditMapper.xml", configuration.getSqlFragments()).parse();
        }
        var auditMapper = new org.mybatis.spring.SqlSessionTemplate(
                new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(configuration))
                .getMapper(com.ghostchu.btn.sparkle.mapper.OperationAuditMapper.class);
        audit = new OperationAuditStore(auditMapper);
    }

    @AfterEach
    void clean() {
        SecurityContextHolder.clearContext();
        if (database != null) {
            root.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    @Test
    void filtersAnonymizesAndExpiresRealCompressedEvents() throws Exception {
        var now = OffsetDateTime.now();
        var request = UUID.randomUUID();
        var oldEvent = UUID.randomUUID();
        var target = audit.resource(Target.USER, "102");
        var transaction = new TransactionTemplate(transactionManager);
        sql.update("""
                INSERT INTO userapp (id, app_id, app_secret, created_at, owner, comment)
                VALUES (700, 'audit-application', 'test-secret', now(), 102, '')
                """);
        var oldOwnerLink = new OperationAuditStore.Resource(Target.APPLICATION, null, "700", java.util.List.of(101L));
        transaction.executeWithoutResult(status -> {
            audit.append(draft(oldEvent, now.minusDays(2), request, target), Outcome.SUCCEEDED);
            audit.append(draft(UUID.randomUUID(), now.minusDays(31), request, target), Outcome.FAILED);
            audit.append(draft(UUID.randomUUID(), now.minusDays(2), request, oldOwnerLink), Outcome.SUCCEEDED);
        });
        var compression = policy("policy_compression");
        var retention = policy("policy_retention");
        assertEquals("1 day", compression.get("age"));
        assertEquals("30 days", retention.get("age"));
        sql.execute("CALL run_job(" + compression.get("job_id") + ")");
        assertEquals(Boolean.TRUE, sql.queryForObject("""
                SELECT is_compressed FROM timescaledb_information.chunks
                WHERE hypertable_name = 'operation_audit_events' AND range_start <= ? AND range_end > ?
                """, Boolean.class, now.minusDays(2), now.minusDays(2)));

        var controller = new AdminOperationAuditController(audit);
        var found = controller.search(query(now, 101L, "102", request, false));
        assertEquals(1, found.total());
        assertEquals(oldEvent, found.records().getFirst().id());
        assertEquals("101", found.records().getFirst().actorId());
        assertEquals("102", found.records().getFirst().targetId());
        assertEquals(1, controller.search(applicationQuery(now, request)).total());

        var users = mock(UserMapper.class);
        var trail = new OperationAuditTrail(users, audit, transactionManager);
        transaction.executeWithoutResult(status -> {
            sql.update("""
                    INSERT INTO user_account_deletion_request (user_id, status, cooling_ends_at, completed_at)
                    VALUES (102, 'COMPLETED', now(), now())
                    """);
            trail.anonymizeCompletedAccount(102);
            audit.append(draft(UUID.randomUUID(), now.minusMinutes(1), request, target), Outcome.SUCCEEDED);
        });
        assertEquals(0, controller.search(query(now, null, "102", request, null)).total());
        assertEquals(0, controller.search(applicationQuery(now, request)).total());
        var anonymized = controller.search(query(now, 101L, null, request, true));
        assertEquals(2, anonymized.total());
        assertTrue(anonymized.records().stream().allMatch(entry -> entry.targetAnonymized() && entry.targetId() == null));
        transaction.executeWithoutResult(status -> {
            sql.update("""
                    INSERT INTO user_account_deletion_request (user_id, status, cooling_ends_at, completed_at)
                    VALUES (101, 'COMPLETED', now(), now())
                    """);
            trail.anonymizeCompletedAccount(101);
        });
        assertEquals(0, controller.search(query(now, 101L, null, request, null)).total());
        assertTrue(controller.search(query(now, null, null, request, true)).records().stream()
                .allMatch(entry -> entry.actorAnonymized() && entry.actorId() == null));

        sql.execute("CALL run_job(" + retention.get("job_id") + ")");
        var identityJob = sql.queryForObject("""
                SELECT job_id FROM timescaledb_information.jobs
                WHERE proc_name = 'expire_operation_audit_identities'
                """, Integer.class);
        sql.execute("CALL run_job(" + identityJob + ")");
        assertEquals(0, countOld("operation_audit_events"));
        assertEquals(0, countOld("operation_audit_identities"));
    }

    @Test
    void writesByRoleRollBackTogetherAndAuditSearchIsAdminOnly() throws Exception {
        var users = mock(UserMapper.class);
        var adminUsers = mock(IUserService.class);
        var trail = new OperationAuditTrail(users, audit, transactionManager);
        var writes = new AspectJProxyFactory(new WriteController(sql));
        writes.setProxyTargetClass(true);
        writes.addAspect(new OperationAuditAspect(trail));
        var mvc = MockMvcBuilders.standaloneSetup((Object) writes.getProxy(), new AdminOperationAuditController(audit))
                .addInterceptors(AuditWebConfiguration.interceptor(trail))
                .addMappedInterceptors(new String[]{"/api/admin/**"}, new AdminAccessInterceptor(adminUsers))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        for (var role : new String[]{"user", "moderator", "admin"}) {
            var user = new User().setId(101L).setRole(role);
            when(users.selectById(101L)).thenReturn(user);
            when(adminUsers.getById(101L)).thenReturn(user);
            var principal = new SparkleUserDetails(user, null);
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
            mvc.perform(post("/api/ui/audit-test/102")).andExpect(status().isOk())
                    .andExpect(header().exists(OperationAuditTrail.REQUEST_HEADER));
            mvc.perform(get("/api/admin/audit-logs").param("role", role.toUpperCase()))
                    .andExpect(status().is(role.equals("admin") ? 200 : 403));
        }
        mvc.perform(get("/api/admin/audit-logs").param("actorId", "outside-range"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/ui/audit-test/102/fail")).andExpect(status().isInternalServerError());
        assertEquals("changed", sql.queryForObject("SELECT nickname FROM public.\"user\" WHERE id = 102", String.class));
        assertEquals(3, sql.queryForObject("""
                SELECT count(*) FROM operation_audit_events WHERE outcome = 'SUCCEEDED'
                """, Integer.class));
        assertEquals(1, sql.queryForObject("""
                SELECT count(*) FROM operation_audit_events WHERE outcome = 'FAILED'
                """, Integer.class));
        assertEquals(3, sql.queryForObject("SELECT count(DISTINCT actor_role) FROM operation_audit_events",
                Integer.class));
    }

    private int countOld(String table) {
        return sql.queryForObject("SELECT count(*) FROM " + table + " WHERE occurred_at < now() - interval '30 days'",
                Integer.class);
    }

    private java.util.Map<String, Object> policy(String name) {
        return sql.queryForMap("""
                SELECT job_id, coalesce(config->>'compress_after', config->>'drop_after') AS age
                FROM timescaledb_information.jobs WHERE hypertable_name = 'operation_audit_events' AND proc_name = ?
                """, name);
    }

    private static Query query(OffsetDateTime now, Long actor, String target, UUID request, Boolean anonymized) {
        return new Query(now.minusDays(40), now.plusSeconds(1), actor, null, Module.USERS, Operation.UPDATE,
                null, Target.USER, target, request, anonymized, 1, 25);
    }

    private static Query applicationQuery(OffsetDateTime now, UUID request) {
        return new Query(now.minusDays(7), now.plusSeconds(1), null, null, null, null, null,
                Target.APPLICATION, "700", request, null, 1, 25);
    }

    private static OperationAuditStore.Draft draft(UUID id, OffsetDateTime time, UUID request,
                                                    OperationAuditStore.Resource target) {
        return new OperationAuditStore.Draft(id, request, time, 101L, Role.MODERATOR,
                Module.USERS, Operation.UPDATE, "PUT /api/admin/users/{id}", target);
    }

    @RestController
    static class WriteController {
        private final JdbcTemplate sql;

        WriteController(JdbcTemplate sql) {
            this.sql = sql;
        }

        @AuditWrite(module = Module.USERS, operation = Operation.UPDATE, target = Target.USER, targetVariable = "id")
        @PostMapping("/api/ui/audit-test/{id}")
        public void update() {
            sql.update("UPDATE public.\"user\" SET nickname = 'changed' WHERE id = 102");
        }

        @AuditWrite(module = Module.USERS, operation = Operation.UPDATE, target = Target.USER, targetVariable = "id")
        @PostMapping("/api/ui/audit-test/{id}/fail")
        public void fail() {
            sql.update("UPDATE public.\"user\" SET nickname = 'rolled back' WHERE id = 102");
            throw new IllegalStateException("test rollback");
        }
    }
}
