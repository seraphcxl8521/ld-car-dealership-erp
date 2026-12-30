package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class HrAttendancePerformanceIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ac1EmployeeWithoutAccountAndResignationKicksOutSessionImmediately() throws Exception {
        String hradmin = login(1001, "hradmin-a");

        JsonNode dept = body(post("/api/hr/departments")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"storeId":1101,"parentId":0,"deptCode":"AC1-AFTERSALES","deptName":"AC1 售后车间",
                         "sortOrder":9,"status":"ACTIVE"}
                        """));
        long departmentId = dept.get("id").asLong();

        JsonNode technician = body(post("/api/hr/employees")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"departmentId":%d,"employeeNo":"AC1-TECH-001","employeeName":"技师甲",
                         "mobile":"13800009991","jobTitle":"维修技师","employmentStatus":"ACTIVE"}
                        """.formatted(departmentId)));
        long technicianId = technician.get("id").asLong();
        assertThat(technician.hasNonNull("userId")).isFalse();

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM hr_employee
                WHERE tenant_id = 1001 AND id = ? AND user_id IS NULL
                """, Integer.class, technicianId)).isEqualTo(1);

        String salesToken = login(1001, "sales-a1");
        long originalVersion = jdbcTemplate.queryForObject(
                "SELECT token_version FROM sys_user WHERE tenant_id = 1001 AND id = 3002",
                Long.class);
        long saneUserId = 880000000000000001L;
        jdbcTemplate.update("""
                INSERT INTO sys_user
                (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at)
                SELECT ?, 1001, ?, password_hash, '顾问乙', 1101, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                FROM sys_user WHERE tenant_id = 1001 AND id = 3002
                """, saneUserId, "ac1-sales-" + System.nanoTime());
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
                VALUES (?, 1001, ?, 2002, 1101, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, saneUserId + 1, saneUserId);
        String employeeToken = login(1001, "sales-a1");
        JsonNode login = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":1001,"username":"%s","password":"%s"}
                        """.formatted(jdbcTemplate.queryForObject(
                        "SELECT username FROM sys_user WHERE id = ?", String.class, saneUserId), PASSWORD)));
        employeeToken = login.get("token").asText();
        JsonNode employee = body(post("/api/hr/employees")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"departmentId":%d,"userId":%d,"employeeNo":"AC1-SALES-002","employeeName":"顾问乙",
                         "mobile":"13800009992","jobTitle":"销售顾问","employmentStatus":"ACTIVE"}
                        """.formatted(departmentId, saneUserId)));
        long employeeId = employee.get("id").asLong();

        body(post("/api/hr/employees/" + employeeId + "/resign")
                .header("Authorization", "Bearer " + hradmin));
        Map<String, Object> user = jdbcTemplate.queryForMap(
                "SELECT status, token_version FROM sys_user WHERE tenant_id = 1001 AND id = ?", saneUserId);
        assertThat(user.get("status")).isEqualTo("RESIGNED");
        assertThat(((Number) user.get("token_version")).longValue()).isGreaterThan(1L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_user_role WHERE tenant_id = 1001 AND user_id = ?
                """, Integer.class, saneUserId)).isGreaterThan(0);
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isUnauthorized());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_user_role WHERE tenant_id = 1001 AND user_id = 3002
                """, Integer.class)).isGreaterThan(0);

        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = 1001 AND user_id = ?", saneUserId);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = 1001 AND id = ?", saneUserId);
        jdbcTemplate.update("UPDATE hr_employee SET employment_status = 'ACTIVE', resign_date = NULL WHERE id = ?",
                employeeId);
    }

    @Test
    void ac2ManualAdjustmentIsProtectedFromResync() throws Exception {
        String hradmin = login(1001, "hradmin-a");
        jdbcTemplate.update("DELETE FROM hr_attendance_daily WHERE tenant_id = 1001 AND work_date BETWEEN DATE '2026-12-01' AND DATE '2026-12-10' AND employee_id IN (5101, 5102, 5103)");
        jdbcTemplate.update("DELETE FROM hr_ext_sync_log WHERE tenant_id = 1001 AND triggered_by = 'AC2-TEST'");

        JsonNode firstSync = body(post("/api/hr/sync/attendance")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-10\"}"));
        assertThat(firstSync.get("status").asText()).isEqualTo("SUCCESS");
        long attendanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM hr_attendance_daily
                WHERE tenant_id = 1001 AND employee_id = 5101 AND work_date = DATE '2026-12-05'
                """, Long.class);

        JsonNode adjusted = body(post("/api/hr/attendance/" + attendanceId + "/adjust")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"attendanceStatus":"NORMAL","lateMinutes":0,"earlyLeaveMinutes":0,
                         "leaveHours":0,"overtimeHours":0,"workDayValue":1.0,
                         "reason":"客户现场核实已正常出勤"}
                        """));
        assertThat(adjusted.get("attendanceStatus").asText()).isEqualTo("NORMAL");
        assertThat(adjusted.get("adjustStatus").asText()).isEqualTo("MANUALLY_ADJUSTED");
        String rawSnapshot = adjusted.get("rawSnapshotJson").toString();
        assertThat(rawSnapshot).contains("MISSING_CARD");

        JsonNode secondSync = body(post("/api/hr/sync/attendance")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-10\"}"));
        assertThat(secondSync.get("skippedAdjustedCount").asInt()).isGreaterThanOrEqualTo(1);
        Map<String, Object> after = jdbcTemplate.queryForMap("""
                SELECT attendance_status, adjust_status, adjust_reason, raw_snapshot_json
                FROM hr_attendance_daily WHERE id = ?
                """, attendanceId);
        assertThat(after.get("attendance_status")).isEqualTo("NORMAL");
        assertThat(after.get("adjust_status")).isEqualTo("MANUALLY_ADJUSTED");
        assertThat(after.get("adjust_reason")).isEqualTo("客户现场核实已正常出勤");
        Object rawAfter = after.get("raw_snapshot_json");
        assertThat(rawAfter instanceof byte[] bytes
                ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(rawAfter))
                .contains("MISSING_CARD");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'HR_ATTENDANCE_ADJUSTED' AND target_id = ?
                """, Integer.class, attendanceId)).isEqualTo(1);
    }

    @Test
    void ac3MonthlyLockBlocksSyncAndAdjustUntilAuthorizedUnlock() throws Exception {
        String hradmin = login(1001, "hradmin-a");
        String storehr = login(1001, "storehr-a1");
        String gm = login(1001, "gm-a1");

        jdbcTemplate.update("DELETE FROM hr_attendance_period_lock WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = '2026-11'");
        jdbcTemplate.update("""
                INSERT INTO hr_attendance_daily
                (id, tenant_id, store_id, department_id, employee_id, work_date, attendance_status,
                 late_minutes, early_leave_minutes, leave_hours, overtime_hours, work_day_value,
                 source_type, raw_snapshot_json, adjust_status, created_at, updated_at)
                VALUES (23101, 1001, 1101, 20003, 5101, DATE '2026-11-02', 'NORMAL', 0, 0, 0, 0, 1.00,
                        'MANUAL', '{"status":"NORMAL"}', 'ORIGINAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        JsonNode locked = body(post("/api/hr/attendance/locks")
                .header("Authorization", "Bearer " + storehr)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"yearMonth\":\"2026-11\"}"));
        assertThat(locked.get("lockStatus").asText()).isEqualTo("LOCKED");

        long attendanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM hr_attendance_daily
                WHERE tenant_id = 1001 AND store_id = 1101 AND work_date = DATE '2026-11-02'
                ORDER BY id LIMIT 1
                """, Long.class);
        mockMvc.perform(post("/api/hr/attendance/" + attendanceId + "/adjust")
                        .header("Authorization", "Bearer " + hradmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"attendanceStatus\":\"NORMAL\",\"reason\":\"locked test\"}"))
                .andExpect(status().isConflict());
        JsonNode skippedLockedSync = body(post("/api/hr/sync/attendance")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"startDate\":\"2026-11-01\",\"endDate\":\"2026-11-02\"}"));
        assertThat(skippedLockedSync.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(skippedLockedSync.get("skippedAdjustedCount").asInt()).isGreaterThan(0);

        mockMvc.perform(post("/api/hr/attendance/locks/unlock")
                        .header("Authorization", "Bearer " + storehr)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":1101,\"yearMonth\":\"2026-11\",\"reason\":\"store hr cannot unlock\"}"))
                .andExpect(status().isForbidden());

        JsonNode unlocked = body(post("/api/hr/attendance/locks/unlock")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"yearMonth\":\"2026-11\",\"reason\":\"核对补充材料后解锁\"}"));
        assertThat(unlocked.get("lockStatus").asText()).isEqualTo("OPEN");
        JsonNode afterUnlock = body(post("/api/hr/sync/attendance")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"startDate\":\"2026-11-01\",\"endDate\":\"2026-11-02\"}"));
        assertThat(afterUnlock.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'HR_ATTENDANCE_PERIOD_UNLOCKED'
                  AND target_id = ?
                """, Integer.class, unlocked.get("id").asLong())).isEqualTo(1);
    }

    @Test
    void ac4HybridMetricsApprovalConfirmationAndFrozenSnapshot() throws Exception {
        String hradmin = login(1001, "hradmin-a");
        String gm = login(1001, "gm-a1");

        long planId = 24001L;
        jdbcTemplate.update("DELETE FROM hr_perf_review WHERE tenant_id = 1001 AND period_key = '2026-12' AND employee_id = 5101");
        jdbcTemplate.update("""
                DELETE FROM sal_order WHERE tenant_id = 1001 AND order_no LIKE 'SO-AC4-METRIC-%'
                """);
        jdbcTemplate.update("""
                UPDATE sal_order SET sales_consultant_id = 3005
                WHERE tenant_id = 1001 AND order_no = 'SO-DEMO-CRM-DEC'
                """);
        List<Map<String, Object>> existingDeliveries = jdbcTemplate.queryForList("""
                SELECT id, delivered_at FROM sal_order
                WHERE tenant_id = 1001 AND sales_consultant_id = 3002 AND status = 'DELIVERED'
                  AND delivered_at >= TIMESTAMP '2026-12-01 00:00:00'
                  AND delivered_at < TIMESTAMP '2027-01-01 00:00:00'
                """);
        for (Map<String, Object> order : existingDeliveries) {
            jdbcTemplate.update("UPDATE sal_order SET delivered_at = TIMESTAMP '2026-11-20 10:00:00' WHERE id = ?",
                    order.get("id"));
        }
        jdbcTemplate.update("""
                DELETE FROM hr_attendance_daily WHERE tenant_id = 1001 AND employee_id = 5101
                  AND work_date BETWEEN DATE '2026-12-01' AND DATE '2026-12-31'
                """);
        for (int i = 0; i < 8; i++) {
            long id = 880000000L + i;
            jdbcTemplate.update("""
                    INSERT INTO sal_order
                    (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vin,
                     vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method,
                     created_at, delivered_at, updated_at)
                    VALUES (?, 1001, 1101, ?, 6001, 3002, ?, 16000000, 16000000, 'DELIVERED',
                            'SPOT', 'FULL', TIMESTAMP '2026-12-02 09:00:00',
                            TIMESTAMP '2026-12-15 10:00:00', TIMESTAMP '2026-12-15 10:00:00')
                    """, id, "SO-AC4-METRIC-" + i, "VIN-AC4-METRIC-" + i);
        }
        for (int day = 1; day <= 22; day++) {
            jdbcTemplate.update("""
                    INSERT INTO hr_attendance_daily
                    (id, tenant_id, store_id, department_id, employee_id, work_date, attendance_status,
                     late_minutes, early_leave_minutes, leave_hours, overtime_hours, work_day_value,
                     source_type, raw_snapshot_json, adjust_status, created_at, updated_at)
                    VALUES (?, 1001, 1101, 20003, 5101, ?, 'NORMAL', 0, 0, 0, 0, 1.00,
                            'MANUAL', '{"status":"NORMAL"}', 'ORIGINAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, 881000000L + day, java.sql.Date.valueOf("2026-12-" + String.format("%02d", day)));
        }

        JsonNode generated = body(post("/api/hr/performance/reviews/generate")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"planId":%d,"periodKey":"2026-12","employeeIds":[5101]}
                        """.formatted(planId)));
        assertThat(generated).hasSize(1);
        JsonNode review = generated.get(0).get("review");
        long reviewId = review.get("id").asLong();
        assertThat(review.get("status").asText()).isEqualTo("SELF_EVAL");

        JsonNode self = body(post("/api/hr/performance/reviews/" + reviewId + "/self-eval")
                .header("Authorization", "Bearer " + login(1001, "sales-a1"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"selfEvalScore\":95,\"selfEvalComment\":\"本月重点客户交付完成\"}"));
        assertThat(self.get("review").get("status").asText()).isEqualTo("MANAGER_EVAL");

        JsonNode afterRefresh = body(post("/api/hr/performance/reviews/" + reviewId + "/refresh")
                .header("Authorization", "Bearer " + hradmin));
        assertThat(afterRefresh.get("review").get("systemTotalScore").decimalValue())
                .isEqualByComparingTo("68.00");
        assertThat(afterRefresh.get("review").get("systemGrade").asText()).isEqualTo("C");

        JsonNode scored = body(post("/api/hr/performance/reviews/" + reviewId + "/manager-eval")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"manualScores":[{"itemCode":"MANAGER_REVIEW","score":90,"comment":"稳定发挥"}]}
                        """));
        assertThat(scored.get("review").get("systemTotalScore").decimalValue())
                .isEqualByComparingTo("86.00");
        assertThat(scored.get("review").get("systemGrade").asText()).isEqualTo("A");

        JsonNode submitted = body(post("/api/hr/performance/reviews/" + reviewId + "/submit")
                .header("Authorization", "Bearer " + hradmin));
        assertThat(submitted.get("review").get("status").asText()).isEqualTo("PENDING_APPROVAL");
        assertThat(submitted.get("review").get("snapshotFrozen").asBoolean()).isTrue();
        long approvalId = submitted.get("review").get("approvalInstanceId").asLong();

        mockMvc.perform(post("/api/hr/performance/reviews/" + reviewId + "/refresh")
                        .header("Authorization", "Bearer " + hradmin))
                .andExpect(status().isConflict());

        body(post("/api/approvals/" + approvalId + "/reject")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"退回补充评分依据\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM hr_perf_review WHERE id = ?", String.class, reviewId))
                .isEqualTo("MANAGER_EVAL");

        JsonNode resubmitted = body(post("/api/hr/performance/reviews/" + reviewId + "/submit")
                .header("Authorization", "Bearer " + hradmin));
        approvalId = resubmitted.get("review").get("approvalInstanceId").asLong();
        body(post("/api/approvals/" + approvalId + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"同意定档 A\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM hr_perf_review WHERE id = ?", String.class, reviewId))
                .isEqualTo("CONFIRMED");
        BigDecimal frozenScore = jdbcTemplate.queryForObject(
                "SELECT system_total_score FROM hr_perf_review WHERE id = ?", BigDecimal.class, reviewId);
        assertThat(frozenScore).isEqualByComparingTo("86.00");

        jdbcTemplate.update("DELETE FROM sal_order WHERE tenant_id = 1001 AND order_no LIKE 'SO-AC4-METRIC-%'");
        jdbcTemplate.update("""
                UPDATE sal_order SET sales_consultant_id = 3005
                WHERE tenant_id = 1001 AND order_no = 'SO-DEMO-CRM-DEC'
                """);
        for (Map<String, Object> order : existingDeliveries) {
            jdbcTemplate.update("UPDATE sal_order SET delivered_at = ? WHERE id = ?",
                    order.get("delivered_at"), order.get("id"));
        }
        jdbcTemplate.update("DELETE FROM hr_attendance_daily WHERE tenant_id = 1001 AND employee_id = 5101 AND work_date BETWEEN DATE '2026-12-01' AND DATE '2026-12-31'");
        JsonNode detail = body(get("/api/hr/performance/reviews/" + reviewId)
                .header("Authorization", "Bearer " + hradmin));
        assertThat(detail.get("review").get("systemTotalScore").decimalValue())
                .isEqualByComparingTo("86.00");
        assertThat(detail.get("items")).allSatisfy(item ->
                assertThat(item.get("snapshotFlag").asBoolean()).isTrue());

        jdbcTemplate.update("DELETE FROM hr_perf_review WHERE id = ?", reviewId);
    }

    @Test
    void ac5SelfScopeAndSecretMaskingAreEnforced() throws Exception {
        String hradmin = login(1001, "hradmin-a");
        JsonNode config = body(post("/api/hr/sync-config")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"providerType":"DINGTALK","corpId":"CORP-AC5","appKey":"ding-app-key",
                         "appSecret":"super-secret-value-123","syncEnabled":false,"autoSyncCron":"0 2 * * *"}
                        """));
        assertThat(config.toString()).doesNotContain("super-secret-value-123");
        assertThat(config.get("appSecretConfigured").asBoolean()).isTrue();
        assertThat(config.get("appSecretMasked").asText()).isEqualTo("********");

        JsonNode current = body(get("/api/hr/sync-config")
                .header("Authorization", "Bearer " + hradmin));
        assertThat(current.toString()).doesNotContain("super-secret-value-123");
        assertThat(String.valueOf(jdbcTemplate.queryForObject("""
                SELECT app_secret_encrypted FROM hr_ext_sync_config WHERE tenant_id = 1001
                """, String.class))).doesNotContain("super-secret-value-123");

        String sales = login(1001, "sales-a1");
        jdbcTemplate.update("""
                INSERT INTO hr_attendance_daily
                (id, tenant_id, store_id, department_id, employee_id, work_date, attendance_status,
                 late_minutes, early_leave_minutes, leave_hours, overtime_hours, work_day_value,
                 source_type, raw_snapshot_json, adjust_status, created_at, updated_at)
                VALUES (23201, 1001, 1101, 20003, 5101, DATE '2026-12-20', 'NORMAL', 0, 0, 0, 0, 1.00,
                        'MANUAL', '{"status":"NORMAL"}', 'ORIGINAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        JsonNode attendance = body(get("/api/hr/attendance")
                .header("Authorization", "Bearer " + sales));
        assertThat(attendance.size()).isGreaterThan(0);
        for (JsonNode record : attendance) {
            assertThat(record.get("employeeId").asLong()).isEqualTo(5101L);
        }
        JsonNode reviews = body(get("/api/hr/performance/reviews")
                .header("Authorization", "Bearer " + sales));
        for (JsonNode review : reviews.get("items")) {
            assertThat(review.get("review").get("employeeId").asLong()).isEqualTo(5101L);
        }
        JsonNode filteredReviews = body(get("/api/hr/performance/reviews?keyword=张")
                .header("Authorization", "Bearer " + sales));
        assertThat(filteredReviews.get("total").asLong()).isLessThanOrEqualTo(reviews.get("total").asLong());
        org.springframework.test.web.servlet.MvcResult reviewExport = mockMvc.perform(
                        get("/api/hr/performance/reviews/export")
                                .header("Authorization", "Bearer " + sales))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request()
                        .asyncStarted())
                .andReturn();
        String reviewsCsv = new String(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .asyncDispatch(reviewExport))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(reviewsCsv).startsWith("\uFEFF考核单号,员工姓名,周期类型");
        mockMvc.perform(get("/api/hr/attendance")
                        .header("Authorization", "Bearer " + sales)
                        .param("employeeId", "5102"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/hr/employees/5102")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().is4xxClientError());
        long otherReviewId = jdbcTemplate.queryForObject("""
                SELECT id FROM hr_perf_review WHERE tenant_id = 1001 AND employee_id = 5101 ORDER BY id LIMIT 1
                """, Long.class);
        assertThat(otherReviewId).isNotNull();
        mockMvc.perform(get("/api/hr/performance/reviews/" + otherReviewId)
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/hr/attendance/23011")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().is4xxClientError());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'HR_ACCESS_DENIED' AND result = 'FAIL'
                """, Integer.class)).isGreaterThanOrEqualTo(2);
        mockMvc.perform(get("/api/hr/sync-config")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());

        jdbcTemplate.update("""
                UPDATE hr_ext_sync_config SET provider_type = 'MOCK', corp_id = 'CORP-A1-DEMO',
                    app_key = 'ding-demo-key', app_secret_encrypted = NULL
                WHERE tenant_id = 1001
                """);
    }

    @Test
    void hrModuleDependencyBoundaryIsStrict() throws Exception {
        Path pom = findRepoFile("backend/erp-hr/pom.xml");
        String xml = Files.readString(pom, StandardCharsets.UTF_8);
        assertThat(xml).contains("erp-common", "erp-infra", "erp-approval");
        assertThat(xml).doesNotContain("erp-sales", "erp-aftersales", "erp-crm", "erp-iam");
        Path root = findRepoFile("backend/erp-hr/src/main/java");
        try (var stream = Files.walk(root)) {
            List<Path> sources = stream.filter(path -> path.toString().endsWith(".java")).toList();
            for (Path source : sources) {
                String content = Files.readString(source, StandardCharsets.UTF_8);
                assertThat(content)
                        .doesNotContain("com.ld.cardealer.sales", "com.ld.cardealer.aftersales",
                                "com.ld.cardealer.crm", "com.ld.cardealer.iam");
            }
        }
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"}
                        """.formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }

    private Path findRepoFile(String relative) {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relative);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Missing repo file: " + relative);
    }
}
