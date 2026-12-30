package com.ld.cardealer.crm.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.crm.application.CrmAcquisitionService;
import com.ld.cardealer.crm.application.CrmCareService;
import com.ld.cardealer.crm.domain.CrmCampaign;
import com.ld.cardealer.crm.domain.CrmCareRule;
import com.ld.cardealer.crm.domain.CrmCareTask;
import com.ld.cardealer.crm.domain.CrmChannel;
import com.ld.cardealer.crm.domain.CrmLead;
import com.ld.cardealer.crm.domain.CrmLeadFollowUp;
import com.ld.cardealer.crm.domain.CrmServiceAppointment;
import com.ld.cardealer.crm.domain.CrmTouchLog;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/crm")
public class CrmController {

    private final CrmAcquisitionService acquisitionService;
    private final CrmCareService careService;

    public CrmController(CrmAcquisitionService acquisitionService, CrmCareService careService) {
        this.acquisitionService = acquisitionService;
        this.careService = careService;
    }

    // Channels
    @GetMapping("/channels")
    public ApiResponse<List<CrmChannel>> channels() {
        return ApiResponse.ok(acquisitionService.listChannels());
    }

    @PostMapping("/channels")
    public ApiResponse<CrmChannel> createChannel(@RequestBody CrmAcquisitionService.ChannelRequest request) {
        return ApiResponse.ok(acquisitionService.createChannel(request));
    }

    @PutMapping("/channels/{id}")
    public ApiResponse<CrmChannel> updateChannel(@PathVariable long id,
                                                 @RequestBody CrmAcquisitionService.ChannelRequest request) {
        return ApiResponse.ok(acquisitionService.updateChannel(id, request));
    }

    // Campaigns
    @GetMapping("/campaigns")
    public ApiResponse<List<CrmCampaign>> campaigns() {
        return ApiResponse.ok(acquisitionService.listCampaigns());
    }

    @PostMapping("/campaigns")
    public ApiResponse<CrmCampaign> createCampaign(@RequestBody CrmAcquisitionService.CampaignRequest request) {
        return ApiResponse.ok(acquisitionService.createCampaign(request));
    }

    @PutMapping("/campaigns/{id}")
    public ApiResponse<CrmCampaign> updateCampaign(@PathVariable long id,
                                                   @RequestBody CrmAcquisitionService.CampaignRequest request) {
        return ApiResponse.ok(acquisitionService.updateCampaign(id, request));
    }

    // Leads
    @GetMapping("/leads")
    public ApiResponse<PageResult<CrmAcquisitionService.LeadView>> leads(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long ownerUserId,
            @RequestParam(required = false) Long channelId,
            @RequestParam(required = false) Long campaignId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(acquisitionService.listLeads(PageRequest.of(page, size),
                new CrmAcquisitionService.LeadQuery(status, ownerUserId, channelId, campaignId,
                        keyword, timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/leads/export")
    public ResponseEntity<StreamingResponseBody> exportLeads(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long ownerUserId,
            @RequestParam(required = false) Long channelId,
            @RequestParam(required = false) Long campaignId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return acquisitionService.exportLeads(new CrmAcquisitionService.LeadQuery(status, ownerUserId,
                channelId, campaignId, keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/leads/{id}")
    public ApiResponse<CrmAcquisitionService.LeadView> leadDetail(@PathVariable long id) {
        return ApiResponse.ok(acquisitionService.leadDetail(id));
    }

    @PostMapping("/leads")
    public ApiResponse<CrmAcquisitionService.LeadView> createLead(
            @RequestBody CrmAcquisitionService.CreateLeadRequest request) {
        return ApiResponse.ok(acquisitionService.createLead(request));
    }

    @PutMapping("/leads/{id}")
    public ApiResponse<CrmAcquisitionService.LeadView> updateLead(
            @PathVariable long id, @RequestBody CrmAcquisitionService.UpdateLeadRequest request) {
        return ApiResponse.ok(acquisitionService.updateLead(id, request));
    }

    @PostMapping("/leads/{id}/status")
    public ApiResponse<CrmLead> advanceLead(@PathVariable long id,
                                            @RequestBody Map<String, String> body) {
        return ApiResponse.ok(acquisitionService.advanceLead(id, body.get("status")));
    }

    @PostMapping("/leads/{id}/lose")
    public ApiResponse<CrmLead> loseLead(@PathVariable long id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(acquisitionService.loseLead(id, body.get("reason")));
    }

    @PostMapping("/leads/{id}/assign")
    public ApiResponse<CrmLead> assignLead(@PathVariable long id, @RequestBody Map<String, Long> body) {
        return ApiResponse.ok(acquisitionService.assignLead(id, body.get("ownerUserId")));
    }

    @GetMapping("/leads/{id}/follow-ups")
    public ApiResponse<List<CrmLeadFollowUp>> followUps(@PathVariable long id) {
        acquisitionService.leadDetail(id);
        return ApiResponse.ok(acquisitionService.followUps(id));
    }

    @PostMapping("/leads/{id}/follow-ups")
    public ApiResponse<CrmLeadFollowUp> addFollowUp(
            @PathVariable long id, @RequestBody CrmAcquisitionService.FollowUpRequest request) {
        return ApiResponse.ok(acquisitionService.addFollowUp(id, request));
    }

    @GetMapping("/leads/duplicate-candidates")
    public ApiResponse<List<CrmAcquisitionService.DuplicateCandidate>> duplicateCandidates(
            @RequestParam String mobile) {
        return ApiResponse.ok(acquisitionService.duplicateCandidates(mobile));
    }

    @GetMapping("/leads/{id}/pii")
    public ApiResponse<Map<String, String>> revealLeadMobile(@PathVariable long id) {
        return ApiResponse.ok(Map.of("mobile", acquisitionService.revealLeadMobile(id)));
    }

    // ROI
    @GetMapping("/roi")
    public ApiResponse<List<CrmAcquisitionService.RoiRow>> roi(
            @RequestParam(required = false) Long channelId,
            @RequestParam(required = false) Long campaignId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(acquisitionService.roi(channelId, campaignId, from, to));
    }

    // Care rules
    @GetMapping("/care-rules")
    public ApiResponse<List<CrmCareRule>> careRules() {
        return ApiResponse.ok(careService.listRules());
    }

    @PostMapping("/care-rules")
    public ApiResponse<CrmCareRule> createCareRule(@RequestBody CrmCareService.CareRuleRequest request) {
        return ApiResponse.ok(careService.createRule(request));
    }

    @PutMapping("/care-rules/{id}")
    public ApiResponse<CrmCareRule> updateCareRule(@PathVariable long id,
                                                   @RequestBody CrmCareService.CareRuleRequest request) {
        return ApiResponse.ok(careService.updateRule(id, request));
    }

    // Care tasks
    @GetMapping("/care-tasks")
    public ApiResponse<PageResult<CrmCareTask>> careTasks(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long assigneeUserId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(careService.listTasks(PageRequest.of(page, size),
                new CrmCareService.TaskQuery(status, storeId, assigneeUserId, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/care-tasks/export")
    public ResponseEntity<StreamingResponseBody> exportCareTasks(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long assigneeUserId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return careService.exportTasks(new CrmCareService.TaskQuery(status, storeId, assigneeUserId,
                keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/care-tasks/{id}")
    public ApiResponse<CrmCareTask> careTaskDetail(@PathVariable long id) {
        return ApiResponse.ok(careService.taskDetail(id));
    }

    @PostMapping("/care-tasks/{id}/result")
    public ApiResponse<CrmCareTask> registerResult(
            @PathVariable long id, @RequestBody CrmCareService.TaskResultRequest request) {
        return ApiResponse.ok(careService.registerResult(id, request));
    }

    @PostMapping("/care-tasks/{id}/assign")
    public ApiResponse<CrmCareTask> assignTask(@PathVariable long id, @RequestBody Map<String, Long> body) {
        return ApiResponse.ok(careService.assignTask(id, body.get("assigneeUserId")));
    }

    @PostMapping("/care-tasks/{id}/touch")
    public ApiResponse<CrmTouchLog> sendTouch(@PathVariable long id,
                                              @RequestBody CrmCareService.TouchRequest request) {
        return ApiResponse.ok(careService.sendTouch(id, request));
    }

    @GetMapping("/touch-logs")
    public ApiResponse<List<CrmTouchLog>> touchLogs(
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) Long careTaskId,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String sendStatus) {
        return ApiResponse.ok(careService.listTouchLogs(customerId, careTaskId, channel, sendStatus));
    }

    // Appointments
    @GetMapping("/appointments")
    public ApiResponse<PageResult<CrmServiceAppointment>> appointments(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(careService.listAppointments(PageRequest.of(page, size),
                new CrmCareService.AppointmentQuery(status, keyword, timeField, startDate, endDate,
                        sortField, sortOrder, withTotal)));
    }

    @GetMapping("/appointments/export")
    public ResponseEntity<StreamingResponseBody> exportAppointments(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return careService.exportAppointments(new CrmCareService.AppointmentQuery(status, keyword,
                timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/appointments/{id}")
    public ApiResponse<CrmServiceAppointment> appointmentDetail(@PathVariable long id) {
        return ApiResponse.ok(careService.appointmentDetail(id));
    }

    @PostMapping("/appointments")
    public ApiResponse<CrmServiceAppointment> createAppointment(
            @RequestBody CrmCareService.AppointmentRequest request) {
        return ApiResponse.ok(careService.createAppointment(request));
    }

    @PutMapping("/appointments/{id}/reschedule")
    public ApiResponse<CrmServiceAppointment> rescheduleAppointment(
            @PathVariable long id, @RequestBody CrmCareService.RescheduleRequest request) {
        return ApiResponse.ok(careService.rescheduleAppointment(id, request));
    }

    @PostMapping("/appointments/{id}/cancel")
    public ApiResponse<CrmServiceAppointment> cancelAppointment(@PathVariable long id) {
        return ApiResponse.ok(careService.cancelAppointment(id));
    }

    @PostMapping("/appointments/{id}/arrive")
    public ApiResponse<CrmServiceAppointment> arriveAppointment(@PathVariable long id) {
        return ApiResponse.ok(careService.markArrived(id));
    }

    @PostMapping("/appointments/{id}/no-show")
    public ApiResponse<CrmServiceAppointment> noShowAppointment(@PathVariable long id) {
        return ApiResponse.ok(careService.markNoShow(id));
    }
}
