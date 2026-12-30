package com.ld.cardealer.crm.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.crm.domain.CrmCampaign;
import com.ld.cardealer.crm.domain.CrmChannel;
import com.ld.cardealer.crm.domain.CrmLead;
import com.ld.cardealer.crm.domain.CrmLeadFollowUp;
import com.ld.cardealer.crm.infrastructure.CrmCampaignMapper;
import com.ld.cardealer.crm.infrastructure.CrmChannelMapper;
import com.ld.cardealer.crm.infrastructure.CrmLeadFollowUpMapper;
import com.ld.cardealer.crm.infrastructure.CrmLeadMapper;
import com.ld.cardealer.crm.infrastructure.CrmQueryMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
import com.ld.cardealer.infra.port.SalesDealQuery;
import com.ld.cardealer.infra.port.StoreStaffQuery;
import com.ld.cardealer.infra.privacy.PiiMasking;
import com.ld.cardealer.infra.privacy.PiiCryptoService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.master.api.CustomerVehicleFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.domain.CustomerVehicle;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.Duration;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

@Service
public class CrmAcquisitionService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "nextFollowAt", new DocumentTimeQuery.Field("nextFollowAt", "next_follow_at", DocumentTimeQuery.Kind.DATETIME),
            "lastFollowedAt", new DocumentTimeQuery.Field("lastFollowedAt", "last_followed_at", DocumentTimeQuery.Kind.DATETIME),
            "convertedAt", new DocumentTimeQuery.Field("convertedAt", "converted_at", DocumentTimeQuery.Kind.DATETIME));

    private static final List<String> LEAD_STATUSES = List.of("NEW", "FOLLOWING", "TEST_DRIVEN", "ORDERED", "LOST");
    private static final List<String> ACTIVE_LEAD_STATUSES = List.of("NEW", "FOLLOWING", "TEST_DRIVEN");
    private static final List<String> FOLLOW_TYPES = List.of("PHONE", "WECOM", "VISIT", "TEST_DRIVE");
    private static final List<String> CHANNEL_TYPES = List.of("ONLINE_MEDIA", "SHORT_VIDEO", "WALK_IN",
            "REFERRAL", "OFFLINE_EVENT", "OEM_ASSIGN");

    public record ChannelRequest(String parentId, Integer channelLevel, String channelCode,
                                 String channelName, String channelType, String status) {
    }

    public record CampaignRequest(Long storeId, String campaignCode, String campaignName,
                                  Long channelId, LocalDateTime startAt, LocalDateTime endAt,
                                  Long budgetCents, Long actualCostCents, String status) {
    }

    public record CreateLeadRequest(String customerName, String mobile, Long channelId, Long campaignId,
                                    Long referrerCustomerId, Long intentionVehicleSkuId,
                                    String intentionLevel, Long ownerUserId, LocalDateTime nextFollowAt) {
    }

    public record UpdateLeadRequest(Long channelId, Long campaignId, Long referrerCustomerId,
                                    Long intentionVehicleSkuId, String intentionLevel,
                                    LocalDateTime nextFollowAt) {
    }

    public record FollowUpRequest(String followType, String content, LocalDateTime nextFollowAt) {
    }

    public record LeadQuery(String status, Long ownerUserId, Long channelId, Long campaignId,
                            String keyword, String timeField, String startDate, String endDate,
                            String sortField, String sortOrder, Boolean withTotal) {
        public LeadQuery(String status, Long ownerUserId, Long channelId, Long campaignId,
                         String keyword, String timeField, String startDate, String endDate) {
            this(status, ownerUserId, channelId, campaignId, keyword, timeField, startDate, endDate,
                    null, null, null);
        }

        public LeadQuery(String status, Long ownerUserId, Long channelId, Long campaignId,
                         String keyword, String timeField, String startDate, String endDate,
                         String sortField, String sortOrder) {
            this(status, ownerUserId, channelId, campaignId, keyword, timeField, startDate, endDate,
                    sortField, sortOrder, null);
        }
    }

    private static final Map<String, SFunction<CrmLead, ?>> LEAD_SORT_COLUMNS = Map.of(
            "lead.leadNo", CrmLead::getLeadNo,
            "lead.customerName", CrmLead::getCustomerName,
            "maskedMobile", CrmLead::getMobile,
            "lead.isGroupDuplicate", CrmLead::getIsGroupDuplicate,
            "lead.intentionLevel", CrmLead::getIntentionLevel,
            "lead.status", CrmLead::getStatus,
            "lead.nextFollowAt", CrmLead::getNextFollowAt);

    public record LeadView(CrmLead lead, String maskedMobile, List<DuplicateCandidate> duplicates,
                           List<CrmLeadFollowUp> followUps) {
    }

    public record DuplicateCandidate(String storeId, String ownerUserId, String status, String maskedMobile,
                                     String kind) {
    }

    public record RoiRow(Long channelId, Long campaignId, String name, long leadCount, long testDriveCount,
                         long orderCount, BigDecimal conversionRate, Long cplCents, Long cacCents,
                         long actualCostCents) {
    }

    private final CrmChannelMapper channelMapper;
    private final CrmCampaignMapper campaignMapper;
    private final CrmLeadMapper leadMapper;
    private final CrmLeadFollowUpMapper followUpMapper;
    private final CustomerFacade customerFacade;
    private final CustomerVehicleFacade customerVehicleFacade;
    private final SalesDealQuery salesDealQuery;
    private final StoreStaffQuery storeStaffQuery;
    private final AuditService auditService;
    private final CrmQueryMapper queryMapper;
    private final PiiCryptoService piiCryptoService;
    private final DistributedLock distributedLock;
    private final DocumentExportService exportService;

    public CrmAcquisitionService(CrmChannelMapper channelMapper, CrmCampaignMapper campaignMapper,
                                 CrmLeadMapper leadMapper, CrmLeadFollowUpMapper followUpMapper,
                                 CustomerFacade customerFacade, CustomerVehicleFacade customerVehicleFacade,
                                 SalesDealQuery salesDealQuery, StoreStaffQuery storeStaffQuery,
                                 AuditService auditService, CrmQueryMapper queryMapper,
                                 PiiCryptoService piiCryptoService,
                                 DistributedLock distributedLock,
                                 DocumentExportService exportService) {
        this.channelMapper = channelMapper;
        this.campaignMapper = campaignMapper;
        this.leadMapper = leadMapper;
        this.followUpMapper = followUpMapper;
        this.customerFacade = customerFacade;
        this.customerVehicleFacade = customerVehicleFacade;
        this.salesDealQuery = salesDealQuery;
        this.storeStaffQuery = storeStaffQuery;
        this.auditService = auditService;
        this.queryMapper = queryMapper;
        this.piiCryptoService = piiCryptoService;
        this.distributedLock = distributedLock;
        this.exportService = exportService;
    }

    // ---------- Channels ----------

    public List<CrmChannel> listChannels() {
        TenantContext.CurrentUser current = TenantContext.require();
        return channelMapper.selectList(new LambdaQueryWrapper<CrmChannel>()
                .eq(CrmChannel::getTenantId, current.tenantId())
                .orderByAsc(CrmChannel::getChannelLevel)
                .orderByAsc(CrmChannel::getId));
    }

    @Transactional
    public CrmChannel createChannel(ChannelRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        if (request.channelCode() == null || request.channelCode().isBlank()
                || request.channelName() == null || request.channelName().isBlank()) {
            throw BizException.badRequest("channelCode and channelName are required");
        }
        int level = request.channelLevel() == null ? 1 : request.channelLevel();
        if (level != 1 && level != 2) {
            throw BizException.badRequest("channelLevel must be 1 or 2");
        }
        long parentId = request.parentId() == null || request.parentId().isBlank()
                ? 0L : Long.parseLong(request.parentId().trim());
        if (level == 1 && parentId != 0L) {
            throw BizException.badRequest("Top-level channel must have parentId 0");
        }
        if (level == 2) {
            CrmChannel parent = parentId == 0L ? null : channelMapper.selectById(parentId);
            if (parent == null || !parent.getTenantId().equals(current.tenantId())
                    || parent.getChannelLevel() != 1) {
                throw BizException.badRequest("Second-level channel must belong to a top-level channel");
            }
        }
        String type = request.channelType() == null ? "ONLINE_MEDIA" : request.channelType();
        if (!CHANNEL_TYPES.contains(type)) {
            throw BizException.badRequest("Unsupported channelType");
        }
        Long existing = channelMapper.selectCount(new LambdaQueryWrapper<CrmChannel>()
                .eq(CrmChannel::getTenantId, current.tenantId())
                .eq(CrmChannel::getChannelCode, request.channelCode().trim()));
        if (existing != null && existing > 0) {
            throw BizException.conflict("channelCode already exists");
        }
        CrmChannel channel = new CrmChannel();
        channel.setId(IdWorker.getId());
        channel.setTenantId(current.tenantId());
        channel.setParentId(parentId);
        channel.setChannelLevel(level);
        channel.setChannelCode(request.channelCode().trim());
        channel.setChannelName(request.channelName().trim());
        channel.setChannelType(type);
        channel.setStatus(normalizeStatus(request.status()));
        channel.setCreatedAt(LocalDateTime.now());
        channelMapper.insert(channel);
        auditService.record("WRITE", "CRM_CHANNEL_CREATED", "CRM_CHANNEL", channel.getId(),
                channel.getChannelCode(), null, "Channel created", "SUCCESS");
        return channel;
    }

    @Transactional
    public CrmChannel updateChannel(long id, ChannelRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        CrmChannel channel = channelMapper.selectById(id);
        if (channel == null || !channel.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Channel not found");
        }
        if (request.channelName() != null && !request.channelName().isBlank()) {
            channel.setChannelName(request.channelName().trim());
        }
        if (request.channelType() != null && CHANNEL_TYPES.contains(request.channelType())) {
            channel.setChannelType(request.channelType());
        }
        if (request.status() != null) {
            channel.setStatus(normalizeStatus(request.status()));
        }
        channelMapper.updateById(channel);
        auditService.record("WRITE", "CRM_CHANNEL_UPDATED", "CRM_CHANNEL", channel.getId(),
                channel.getChannelCode(), null, "Channel updated", "SUCCESS");
        return channel;
    }

    // ---------- Campaigns ----------

    public List<CrmCampaign> listCampaigns() {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<CrmCampaign> query = new LambdaQueryWrapper<CrmCampaign>()
                .eq(CrmCampaign::getTenantId, current.tenantId())
                .orderByDesc(CrmCampaign::getId);
        if (current.hasRegionScope()) {
            List<Long> storeIds = visibleStoreIds(current);
            if (storeIds.isEmpty()) {
                query.eq(CrmCampaign::getStoreId, 0L);
            } else {
                query.and(wrapper -> wrapper.in(CrmCampaign::getStoreId, storeIds)
                        .or().eq(CrmCampaign::getStoreId, 0L));
            }
        } else if (!current.hasAllTenantScope()) {
            query.in(CrmCampaign::getStoreId, 0L, current.currentStoreId());
        }
        return campaignMapper.selectList(query);
    }

    @Transactional
    public CrmCampaign createCampaign(CampaignRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot create campaigns");
        }
        if (request.campaignCode() == null || request.campaignCode().isBlank()
                || request.campaignName() == null || request.campaignName().isBlank()
                || request.channelId() == null) {
            throw BizException.badRequest("campaignCode, campaignName and channelId are required");
        }
        long storeId = request.storeId() == null ? current.currentStoreId() : request.storeId();
        if (!current.hasRole("GROUP_ADMIN") && storeId != current.currentStoreId()) {
            throw BizException.forbidden("Only GROUP_ADMIN can create group campaigns");
        }
        CrmChannel channel = channelMapper.selectById(request.channelId());
        if (channel == null || !channel.getTenantId().equals(current.tenantId())) {
            throw BizException.badRequest("Channel not found");
        }
        if (request.startAt() != null && request.endAt() != null
                && !request.startAt().isBefore(request.endAt())) {
            throw BizException.badRequest("startAt must be before endAt");
        }
        long budget = request.budgetCents() == null ? 0L : request.budgetCents();
        long actual = request.actualCostCents() == null ? 0L : request.actualCostCents();
        if (budget < 0 || actual < 0) {
            throw BizException.badRequest("Amounts must not be negative");
        }
        Long existing = campaignMapper.selectCount(new LambdaQueryWrapper<CrmCampaign>()
                .eq(CrmCampaign::getTenantId, current.tenantId())
                .eq(CrmCampaign::getCampaignCode, request.campaignCode().trim()));
        if (existing != null && existing > 0) {
            throw BizException.conflict("campaignCode already exists");
        }
        CrmCampaign campaign = new CrmCampaign();
        campaign.setId(IdWorker.getId());
        campaign.setTenantId(current.tenantId());
        campaign.setStoreId(storeId);
        campaign.setCampaignCode(request.campaignCode().trim());
        campaign.setCampaignName(request.campaignName().trim());
        campaign.setChannelId(request.channelId());
        campaign.setStartAt(request.startAt());
        campaign.setEndAt(request.endAt());
        campaign.setBudgetCents(budget);
        campaign.setActualCostCents(actual);
        campaign.setStatus(normalizeStatus(request.status()));
        campaign.setCreatedAt(LocalDateTime.now());
        campaignMapper.insert(campaign);
        auditService.record("WRITE", "CRM_CAMPAIGN_CREATED", "CRM_CAMPAIGN", campaign.getId(),
                campaign.getCampaignCode(), null, "Campaign created", "SUCCESS");
        return campaign;
    }

    @Transactional
    public CrmCampaign updateCampaign(long id, CampaignRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmCampaign campaign = campaignMapper.selectById(id);
        if (campaign == null || !campaign.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Campaign not found");
        }
        if (!current.hasRole("GROUP_ADMIN")
                && (!current.hasAnyRole("SALES_MANAGER", "STORE_GM")
                || campaign.getStoreId() != current.currentStoreId())) {
            throw BizException.forbidden("Current role cannot update this campaign");
        }
        if (request.campaignName() != null && !request.campaignName().isBlank()) {
            campaign.setCampaignName(request.campaignName().trim());
        }
        if (request.startAt() != null) {
            campaign.setStartAt(request.startAt());
        }
        if (request.endAt() != null) {
            campaign.setEndAt(request.endAt());
        }
        if (campaign.getStartAt() != null && campaign.getEndAt() != null
                && !campaign.getStartAt().isBefore(campaign.getEndAt())) {
            throw BizException.badRequest("startAt must be before endAt");
        }
        if (request.budgetCents() != null) {
            if (request.budgetCents() < 0) {
                throw BizException.badRequest("budgetCents must not be negative");
            }
            campaign.setBudgetCents(request.budgetCents());
        }
        if (request.actualCostCents() != null) {
            if (request.actualCostCents() < 0) {
                throw BizException.badRequest("actualCostCents must not be negative");
            }
            campaign.setActualCostCents(request.actualCostCents());
        }
        if (request.status() != null) {
            campaign.setStatus(normalizeStatus(request.status()));
        }
        campaignMapper.updateById(campaign);
        auditService.record("WRITE", "CRM_CAMPAIGN_UPDATED", "CRM_CAMPAIGN", campaign.getId(),
                campaign.getCampaignCode(), null, "Campaign updated", "SUCCESS");
        return campaign;
    }

    // ---------- Leads ----------

    public PageResult<LeadView> listLeads(PageRequest pageRequest, LeadQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? leadCount(current, filter) : 0L;
        List<LeadView> items = new ArrayList<>();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            List<CrmLead> leads = leadPage(current, filter, pageRequest.size(), pageRequest.offset());
            for (CrmLead lead : leads) {
                items.add(new LeadView(lead, PiiMasking.maskMobile(lead.getMobile()),
                        duplicateCandidates(lead.getTenantId(), lead.getStoreId(), lead.getMobile()),
                        followUps(lead.getId())));
            }
        }
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size());
    }

    public ResponseEntity<StreamingResponseBody> exportLeads(LeadQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("status", filter.status());
        auditFilters.put("ownerUserId", filter.ownerUserId());
        auditFilters.put("channelId", filter.channelId());
        auditFilters.put("campaignId", filter.campaignId());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("CRM", "CRM_LEAD", "crm_leads", auditFilters,
                List.of("线索编号", "客户姓名", "手机号", "渠道ID", "活动ID", "意向级别",
                        "负责人ID", "状态", "下次跟进时间", "创建时间"),
                (CrmLead lead) -> List.of(
                        lead.getLeadNo(),
                        lead.getCustomerName(),
                        CsvExportWriter.maskMobile(lead.getMobile()) == null ? ""
                                : CsvExportWriter.maskMobile(lead.getMobile()),
                        lead.getChannelId() == null ? "" : lead.getChannelId(),
                        lead.getCampaignId() == null ? "" : lead.getCampaignId(),
                        lead.getIntentionLevel() == null ? "" : lead.getIntentionLevel(),
                        lead.getOwnerUserId() == null ? "" : lead.getOwnerUserId(),
                        lead.getStatus(),
                        lead.getNextFollowAt() == null ? "" : lead.getNextFollowAt(),
                        lead.getCreatedAt() == null ? "" : lead.getCreatedAt()),
                () -> leadCount(current, filter),
                (page, size) -> leadPage(current, filter, size, (long) (page - 1) * size));
    }

    private long leadCount(TenantContext.CurrentUser current, LeadQuery filter) {
        Long count = leadMapper.selectCount(leadQuery(current, filter));
        return count == null ? 0L : count;
    }

    private List<CrmLead> leadPage(TenantContext.CurrentUser current, LeadQuery filter,
                                   int size, long offset) {
        LambdaQueryWrapper<CrmLead> wrapper = leadQuery(current, filter);
        DocumentSort.Spec sort = DocumentSort.resolve(filter.sortField(), filter.sortOrder(),
                LEAD_SORT_COLUMNS.keySet());
        if (sort == null) {
            wrapper.orderByDesc(CrmLead::getCreatedAt).orderByDesc(CrmLead::getId);
        } else {
            wrapper.orderBy(true, sort.asc(), LEAD_SORT_COLUMNS.get(sort.field()))
                    .orderBy(true, sort.asc(), CrmLead::getId);
        }
        return leadMapper.selectList(wrapper.last("LIMIT " + size + " OFFSET " + offset));
    }

    private LambdaQueryWrapper<CrmLead> leadQuery(TenantContext.CurrentUser current, LeadQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(), TIME_FIELDS);
        LambdaQueryWrapper<CrmLead> query = new LambdaQueryWrapper<CrmLead>()
                .eq(CrmLead::getTenantId, current.tenantId());
        if (current.hasRegionScope()) {
            List<Long> storeIds = visibleStoreIds(current);
            if (storeIds.isEmpty()) {
                query.eq(CrmLead::getStoreId, -1L);
            } else {
                query.in(CrmLead::getStoreId, storeIds);
            }
        } else if (!current.hasAllTenantScope()) {
            query.eq(CrmLead::getStoreId, current.currentStoreId());
        }
        if (current.hasRole("SALES_CONSULTANT") && !current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            if (filter.ownerUserId() != null && filter.ownerUserId() != current.userId()) {
                throw BizException.forbidden("Sales consultant can only view own leads");
            }
            query.eq(CrmLead::getOwnerUserId, current.userId());
        } else if (filter.ownerUserId() != null) {
            query.eq(CrmLead::getOwnerUserId, filter.ownerUserId());
        }
        Set<String> statuses = PageRequest.parseStatuses(filter.status(), Set.copyOf(LEAD_STATUSES));
        if (statuses.size() == 1) {
            query.eq(CrmLead::getStatus, statuses.iterator().next());
        } else if (statuses.size() > 1) {
            query.in(CrmLead::getStatus, statuses);
        }
        if (filter.channelId() != null) {
            query.eq(CrmLead::getChannelId, filter.channelId());
        }
        if (filter.campaignId() != null) {
            query.eq(CrmLead::getCampaignId, filter.campaignId());
        }
        if (filter.keyword() != null && !filter.keyword().isBlank()) {
            String k = filter.keyword().trim();
            query.and(w -> w.like(CrmLead::getCustomerName, k).or().like(CrmLead::getMobile, k)
                    .or().like(CrmLead::getLeadNo, k));
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "nextFollowAt" -> query.ge(CrmLead::getNextFollowAt, range.startInclusive())
                        .lt(CrmLead::getNextFollowAt, range.endExclusive());
                case "lastFollowedAt" -> query.ge(CrmLead::getLastFollowedAt, range.startInclusive())
                        .lt(CrmLead::getLastFollowedAt, range.endExclusive());
                case "convertedAt" -> query.ge(CrmLead::getConvertedAt, range.startInclusive())
                        .lt(CrmLead::getConvertedAt, range.endExclusive());
                default -> query.ge(CrmLead::getCreatedAt, range.startInclusive())
                        .lt(CrmLead::getCreatedAt, range.endExclusive());
            }
        }
        return query;
    }

    public LeadView leadDetail(long leadId) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        return new LeadView(lead, PiiMasking.maskMobile(lead.getMobile()),
                duplicateCandidates(lead.getTenantId(), lead.getStoreId(), lead.getMobile()),
                followUps(lead.getId()));
    }

    public List<DuplicateCandidate> duplicateCandidates(String mobile) {
        TenantContext.CurrentUser current = TenantContext.require();
        return duplicateCandidates(current.tenantId(), current.currentStoreId(), mobile);
    }

    private List<DuplicateCandidate> duplicateCandidates(long tenantId, long currentStoreId, String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return List.of();
        }
        String normalizedMobile = mobile.trim();
        List<DuplicateCandidate> result = new ArrayList<>();
        TenantContext.CurrentUser current = TenantContext.peek();
        List<Map<String, Object>> otherLeads = current == null
                ? queryMapper.listOtherActiveLeads(tenantId, currentStoreId)
                : withAllTenantScope(current,
                () -> queryMapper.listOtherActiveLeads(tenantId, currentStoreId));
        for (Map<String, Object> other : otherLeads) {
            String otherMobile = piiCryptoService.decrypt(String.valueOf(other.get("mobile")));
            if (!normalizedMobile.equals(otherMobile)) {
                continue;
            }
            result.add(new DuplicateCandidate(String.valueOf(other.get("store_id")),
                    String.valueOf(other.get("owner_user_id")), String.valueOf(other.get("status")),
                    PiiMasking.maskMobile(otherMobile), "LEAD"));
        }
        List<Customer> customers = customerFacade.findByMobile(tenantId, normalizedMobile);
        for (Customer customer : customers) {
            if (salesDealQuery.hasDeliveredDeal(tenantId, customer.getId(), currentStoreId)) {
                result.add(new DuplicateCandidate("OTHER", "0", "DELIVERED",
                        PiiMasking.maskMobile(normalizedMobile), "DELIVERED_DEAL"));
            }
        }
        return result;
    }

    @Transactional
    public LeadView createLead(CreateLeadRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("SALES_CONSULTANT", "SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot create leads");
        }
        if (request.mobile() == null || request.mobile().isBlank()) {
            throw BizException.badRequest("mobile is required");
        }
        if (request.channelId() == null) {
            throw BizException.badRequest("channelId is required");
        }
        CrmChannel channel = channelMapper.selectById(request.channelId());
        if (channel == null || !channel.getTenantId().equals(current.tenantId())) {
            throw BizException.badRequest("Channel not found");
        }
        if (request.campaignId() != null) {
            CrmCampaign campaign = campaignMapper.selectById(request.campaignId());
            if (campaign == null || !campaign.getTenantId().equals(current.tenantId())) {
                throw BizException.badRequest("Campaign not found");
            }
        }
        long ownerUserId = request.ownerUserId() == null ? current.userId() : request.ownerUserId();
        if (ownerUserId != current.userId()
                && !current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            throw BizException.forbidden("Only managers can assign leads to another user");
        }
        String mobile = request.mobile().trim();
        DistributedLock.LockHandle lockHandle = distributedLock.tryAcquire(
                "lock:pii:mobile:" + current.tenantId() + ":" + piiCryptoService.hmacHash(mobile),
                Duration.ofSeconds(15));
        if (lockHandle == null) {
            throw BizException.conflict("Customer mobile is being processed by another request; retry later");
        }
        LockSupport.releaseAfterTransaction(lockHandle);
        Customer customer = customerFacade.requireOrCreateByMobile(
                request.customerName(), mobile, current.currentStoreId(),
                request.channelId(), request.campaignId(), request.referrerCustomerId());
        List<DuplicateCandidate> duplicates = duplicateCandidates(
                current.tenantId(), current.currentStoreId(), mobile);
        CrmLead lead = new CrmLead();
        lead.setId(IdWorker.getId());
        lead.setTenantId(current.tenantId());
        lead.setStoreId(current.currentStoreId());
        lead.setLeadNo("LEAD-" + lead.getId());
        lead.setCustomerId(customer.getId());
        lead.setCustomerName(request.customerName() == null || request.customerName().isBlank()
                ? customer.getCustomerName() : request.customerName().trim());
        lead.setMobile(mobile);
        lead.setChannelId(request.channelId());
        lead.setCampaignId(request.campaignId());
        lead.setReferrerCustomerId(request.referrerCustomerId());
        lead.setIntentionVehicleSkuId(request.intentionVehicleSkuId());
        lead.setIntentionLevel(request.intentionLevel());
        lead.setOwnerUserId(ownerUserId);
        lead.setStatus("NEW");
        lead.setIsGroupDuplicate(!duplicates.isEmpty());
        lead.setNextFollowAt(request.nextFollowAt());
        lead.setCreatedAt(LocalDateTime.now());
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.insert(lead);
        auditService.record("WRITE", "CRM_LEAD_CREATED", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Lead created", "SUCCESS");
        return new LeadView(lead, PiiMasking.maskMobile(mobile), duplicates, List.of());
    }

    @Transactional
    public LeadView updateLead(long leadId, UpdateLeadRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (!canEditLead(current, lead)) {
            throw BizException.forbidden("Current user cannot edit this lead");
        }
        if (lead.getStatus().equals("ORDERED") || lead.getStatus().equals("LOST")) {
            throw BizException.conflict("Closed leads cannot be edited");
        }
        if (request.channelId() != null) {
            lead.setChannelId(request.channelId());
        }
        if (request.campaignId() != null) {
            lead.setCampaignId(request.campaignId());
        }
        if (request.referrerCustomerId() != null) {
            lead.setReferrerCustomerId(request.referrerCustomerId());
        }
        if (request.intentionVehicleSkuId() != null) {
            lead.setIntentionVehicleSkuId(request.intentionVehicleSkuId());
        }
        if (request.intentionLevel() != null) {
            lead.setIntentionLevel(request.intentionLevel());
        }
        if (request.nextFollowAt() != null) {
            lead.setNextFollowAt(request.nextFollowAt());
        }
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.updateById(lead);
        auditService.record("WRITE", "CRM_LEAD_UPDATED", "CRM_LEAD", leadId,
                lead.getLeadNo(), null,
                "Lead updated: channel=" + lead.getChannelId() + ", campaign=" + lead.getCampaignId(),
                "SUCCESS", "NORMAL", null);
        return new LeadView(lead, PiiMasking.maskMobile(lead.getMobile()),
                duplicateCandidates(lead.getTenantId(), lead.getStoreId(), lead.getMobile()),
                followUps(lead.getId()));
    }

    @Transactional
    public CrmLead advanceLead(long leadId, String targetStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (!canEditLead(current, lead)) {
            throw BizException.forbidden("Current user cannot edit this lead");
        }
        if (!LEAD_STATUSES.contains(targetStatus)) {
            throw BizException.badRequest("Unsupported lead status");
        }
        if ("ORDERED".equals(targetStatus)) {
            throw BizException.conflict("Leads become ORDERED only when a sales order is created");
        }
        if ("LOST".equals(targetStatus)) {
            throw BizException.badRequest("Use the lose endpoint with a reason");
        }
        List<String> order = List.of("NEW", "FOLLOWING", "TEST_DRIVEN");
        int from = order.indexOf(lead.getStatus());
        int to = order.indexOf(targetStatus);
        if (from < 0 || to < 0 || to <= from) {
            throw BizException.conflict("Invalid lead status transition");
        }
        lead.setStatus(targetStatus);
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.updateById(lead);
        auditService.record("WRITE", "CRM_LEAD_STATUS_CHANGED", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Lead status changed to " + targetStatus, "SUCCESS");
        return lead;
    }

    @Transactional
    public CrmLead loseLead(long leadId, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (!canEditLead(current, lead)) {
            throw BizException.forbidden("Current user cannot edit this lead");
        }
        if (reason == null || reason.isBlank()) {
            throw BizException.badRequest("lostReason is required");
        }
        if ("ORDERED".equals(lead.getStatus()) || "LOST".equals(lead.getStatus())) {
            throw BizException.conflict("Lead is already closed");
        }
        lead.setStatus("LOST");
        lead.setLostReason(reason.trim());
        lead.setLostAt(LocalDateTime.now());
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.updateById(lead);
        auditService.record("WRITE", "CRM_LEAD_LOST", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Lead marked lost: " + reason.trim(), "SUCCESS");
        return lead;
    }

    @Transactional
    public CrmLead assignLead(long leadId, long ownerUserId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            throw BizException.forbidden("Only managers can assign leads");
        }
        CrmLead lead = requireLead(current, leadId);
        requireActiveStaff(current.tenantId(), lead.getStoreId(), ownerUserId);
        lead.setOwnerUserId(ownerUserId);
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.updateById(lead);
        auditService.record("WRITE", "CRM_LEAD_ASSIGNED", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Lead assigned to " + ownerUserId, "SUCCESS");
        return lead;
    }

    public List<CrmLeadFollowUp> followUps(long leadId) {
        return followUpMapper.selectList(new LambdaQueryWrapper<CrmLeadFollowUp>()
                .eq(CrmLeadFollowUp::getLeadId, leadId)
                .orderByDesc(CrmLeadFollowUp::getCreatedAt));
    }

    @Transactional
    public CrmLeadFollowUp addFollowUp(long leadId, FollowUpRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (!canEditLead(current, lead)) {
            throw BizException.forbidden("Current user cannot follow up this lead");
        }
        if (request.followType() == null || !FOLLOW_TYPES.contains(request.followType())) {
            throw BizException.badRequest("Unsupported followType");
        }
        if (request.content() == null || request.content().isBlank()) {
            throw BizException.badRequest("content is required");
        }
        if ("ORDERED".equals(lead.getStatus()) || "LOST".equals(lead.getStatus())) {
            throw BizException.conflict("Closed leads cannot receive follow-ups");
        }
        CrmLeadFollowUp followUp = new CrmLeadFollowUp();
        followUp.setId(IdWorker.getId());
        followUp.setTenantId(current.tenantId());
        followUp.setStoreId(lead.getStoreId());
        followUp.setLeadId(lead.getId());
        followUp.setOperatorId(current.userId());
        followUp.setFollowType(request.followType());
        followUp.setContent(request.content().trim());
        followUp.setNextFollowAt(request.nextFollowAt());
        followUp.setCreatedAt(LocalDateTime.now());
        followUpMapper.insert(followUp);
        if (request.nextFollowAt() != null) {
            lead.setNextFollowAt(request.nextFollowAt());
        }
        if ("TEST_DRIVE".equals(request.followType())
                && ("NEW".equals(lead.getStatus()) || "FOLLOWING".equals(lead.getStatus()))) {
            lead.setStatus("TEST_DRIVEN");
        } else if ("NEW".equals(lead.getStatus())) {
            lead.setStatus("FOLLOWING");
        }
        LocalDateTime followedAt = LocalDateTime.now();
        if (lead.getFirstFollowedAt() == null) {
            lead.setFirstFollowedAt(followedAt);
        }
        lead.setLastFollowedAt(followedAt);
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.updateById(lead);
        auditService.record("WRITE", "CRM_LEAD_FOLLOW_UP_ADDED", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Follow-up added: " + request.followType(), "SUCCESS");
        return followUp;
    }

    public String revealLeadMobile(long leadId) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (!canRevealPii(current, lead)) {
            throw BizException.forbidden("Current user cannot reveal lead mobile");
        }
        auditService.record("SENSITIVE_READ", "CRM_LEAD_PII_REVEALED", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Lead mobile revealed", "SUCCESS");
        return piiCryptoService.decrypt(lead.getMobile());
    }

    // ---------- ROI ----------

    public List<RoiRow> roi(Long channelId, Long campaignId, LocalDate from, LocalDate to) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Long> storeIds = visibleStoreIds(current);
        List<CrmLead> leads = leadMapper.selectList(new LambdaQueryWrapper<CrmLead>()
                .eq(CrmLead::getTenantId, current.tenantId())
                .in(CrmLead::getStoreId, storeIds.isEmpty() ? List.of(-1L) : storeIds));
        Map<Long, CrmLead> leadById = new HashMap<>();
        for (CrmLead lead : leads) {
            leadById.put(lead.getId(), lead);
        }
        List<CrmLeadFollowUp> followUps = followUpMapper.selectList(
                new LambdaQueryWrapper<CrmLeadFollowUp>()
                        .eq(CrmLeadFollowUp::getTenantId, current.tenantId()));
        Set<Long> testDriveLeadIds = new HashSet<>();
        for (CrmLeadFollowUp followUp : followUps) {
            if ("TEST_DRIVE".equals(followUp.getFollowType())
                    && leadById.containsKey(followUp.getLeadId())) {
                testDriveLeadIds.add(followUp.getLeadId());
            }
        }
        for (CrmLead lead : leads) {
            if ("TEST_DRIVEN".equals(lead.getStatus())) {
                testDriveLeadIds.add(lead.getId());
            }
        }
        List<SalesDealQuery.DealAttribution> deals = salesDealQuery.listDeliveredAttributions(
                current.tenantId(), storeIds, from, to);

        Map<String, RoiAccumulator> byChannel = new LinkedHashMap<>();
        Map<String, RoiAccumulator> byCampaign = new LinkedHashMap<>();
        for (CrmLead lead : leads) {
            if (!inDateRange(lead.getCreatedAt(), from, to)) {
                continue;
            }
            if (campaignId != null && !campaignId.equals(lead.getCampaignId())) {
                continue;
            }
            if (channelId != null && !channelId.equals(lead.getChannelId())) {
                continue;
            }
            boolean testDriven = testDriveLeadIds.contains(lead.getId());
            byChannel.computeIfAbsent("C:" + lead.getChannelId(), k -> new RoiAccumulator(lead.getChannelId(), null))
                    .addLead(testDriven);
            if (lead.getCampaignId() != null) {
                byCampaign.computeIfAbsent("P:" + lead.getCampaignId(),
                                k -> new RoiAccumulator(lead.getChannelId(), lead.getCampaignId()))
                        .addLead(testDriven);
            }
        }
        for (SalesDealQuery.DealAttribution deal : deals) {
            if (campaignId != null && !campaignId.equals(deal.campaignId())) {
                continue;
            }
            if (channelId != null && !channelId.equals(deal.channelId())) {
                continue;
            }
            if (deal.channelId() != null) {
                byChannel.computeIfAbsent("C:" + deal.channelId(),
                        k -> new RoiAccumulator(deal.channelId(), null)).orders++;
            }
            if (deal.campaignId() != null) {
                byCampaign.computeIfAbsent("P:" + deal.campaignId(),
                        k -> new RoiAccumulator(deal.channelId(), deal.campaignId())).orders++;
            }
        }
        List<RoiRow> rows = new ArrayList<>();
        Map<Long, CrmChannel> channels = new HashMap<>();
        for (CrmChannel channel : listChannels()) {
            channels.put(channel.getId(), channel);
        }
        Map<Long, CrmCampaign> campaigns = new HashMap<>();
        for (CrmCampaign campaign : listCampaigns()) {
            campaigns.put(campaign.getId(), campaign);
        }
        for (Map.Entry<String, RoiAccumulator> entry : byChannel.entrySet()) {
            RoiAccumulator acc = entry.getValue();
            CrmChannel channel = channels.get(acc.channelId);
            rows.add(acc.toRow(channel == null ? "渠道" : channel.getChannelName(), 0L));
        }
        for (Map.Entry<String, RoiAccumulator> entry : byCampaign.entrySet()) {
            RoiAccumulator acc = entry.getValue();
            CrmCampaign campaign = campaigns.get(acc.campaignId);
            long cost = campaign == null ? 0L : campaign.getActualCostCents();
            rows.add(acc.toRow(campaign == null ? "活动" : campaign.getCampaignName(), cost));
        }
        return rows;
    }

    private boolean inDateRange(LocalDateTime value, LocalDate from, LocalDate to) {
        if (value == null) {
            return false;
        }
        if (from != null && value.isBefore(from.atStartOfDay())) {
            return false;
        }
        return to == null || !value.isAfter(to.plusDays(1).atStartOfDay());
    }

    // ---------- Facade for erp-sales ----------

    public LeadAttribution resolveForOrder(long leadId) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (lead.getStoreId() != current.currentStoreId()) {
            throw BizException.forbidden("Lead does not belong to the current store");
        }
        if (!"NEW".equals(lead.getStatus()) && !"FOLLOWING".equals(lead.getStatus())
                && !"TEST_DRIVEN".equals(lead.getStatus())) {
            throw BizException.conflict("Lead is already converted or lost");
        }
        return new LeadAttribution(lead.getId(), lead.getCustomerId(), lead.getChannelId(),
                lead.getCampaignId(), lead.getReferrerCustomerId());
    }

    public record LeadAttribution(long leadId, long customerId, Long channelId, Long campaignId,
                                  Long referrerCustomerId) {
    }

    @Transactional
    public void markConverted(long leadId, long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmLead lead = requireLead(current, leadId);
        if (!"NEW".equals(lead.getStatus()) && !"FOLLOWING".equals(lead.getStatus())
                && !"TEST_DRIVEN".equals(lead.getStatus())) {
            throw BizException.conflict("Lead is already converted or lost");
        }
        lead.setStatus("ORDERED");
        lead.setConvertedOrderId(orderId);
        lead.setConvertedAt(LocalDateTime.now());
        lead.setUpdatedAt(LocalDateTime.now());
        leadMapper.updateById(lead);
        auditService.record("WRITE", "CRM_LEAD_CONVERTED", "CRM_LEAD", lead.getId(),
                lead.getLeadNo(), null, "Lead converted to order " + orderId, "SUCCESS");
    }

    // ---------- helpers ----------

    private CrmLead requireLead(TenantContext.CurrentUser current, long leadId) {
        CrmLead lead = leadMapper.selectById(leadId);
        if (lead == null || !lead.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Lead not found");
        }
        if (current.hasRegionScope()) {
            if (!visibleStoreIds(current).contains(lead.getStoreId())) {
                throw BizException.notFound("Lead not found in the current store");
            }
        } else if (!current.hasAllTenantScope() && lead.getStoreId() != current.currentStoreId()) {
            throw BizException.notFound("Lead not found in the current store");
        }
        return lead;
    }

    private boolean canEditLead(TenantContext.CurrentUser current, CrmLead lead) {
        if (current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "SALES_MANAGER")) {
            return true;
        }
        return current.hasRole("SALES_CONSULTANT") && lead.getOwnerUserId() == current.userId();
    }

    private boolean canRevealPii(TenantContext.CurrentUser current, CrmLead lead) {
        if (current.hasAnyRole("GROUP_ADMIN", "STORE_GM")) {
            return true;
        }
        return lead.getOwnerUserId() == current.userId();
    }

    private List<Long> visibleStoreIds(TenantContext.CurrentUser current) {
        if (current.hasAllTenantScope()) {
            return current.permittedStoreIds().isEmpty()
                    ? storeStaffQuery.storeIds(current.tenantId())
                    : current.permittedStoreIds();
        }
        if (current.hasRegionScope()) {
            return current.permittedStoreIds();
        }
        return List.of(current.currentStoreId());
    }

    private void requireActiveStaff(long tenantId, long storeId, long userId) {
        if (!storeStaffQuery.isActiveStaff(tenantId, storeId, userId)) {
            throw BizException.badRequest("Assignee is not active staff of the store");
        }
    }

    private <T> T withAllTenantScope(TenantContext.CurrentUser current, Supplier<T> action) {
        TenantContext.set(new TenantContext.CurrentUser(
                current.tenantId(), current.userId(), current.userName(), current.currentStoreId(),
                current.roleCodes(), "ALL_TENANT", current.actorType(), current.delegatedByUserId(),
                current.permittedStoreIds(), current.hasAllStores()));
        try {
            return action.get();
        } finally {
            TenantContext.set(current);
        }
    }

    private void requireGroupAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Only GROUP_ADMIN can manage channels");
        }
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "ACTIVE";
        }
        if (!"ACTIVE".equals(status) && !"INACTIVE".equals(status)) {
            throw BizException.badRequest("status must be ACTIVE or INACTIVE");
        }
        return status;
    }

    private static final class RoiAccumulator {
        final Long channelId;
        final Long campaignId;
        long leads;
        long testDrives;
        long orders;

        RoiAccumulator(Long channelId, Long campaignId) {
            this.channelId = channelId;
            this.campaignId = campaignId;
        }

        void addLead(boolean testDriven) {
            leads++;
            if (testDriven) {
                testDrives++;
            }
        }

        RoiRow toRow(String name, long actualCostCents) {
            BigDecimal conversionRate = leads == 0 ? null
                    : BigDecimal.valueOf(orders).divide(BigDecimal.valueOf(leads), 4, RoundingMode.HALF_UP);
            Long cpl = leads == 0 ? null : actualCostCents / leads;
            Long cac = orders == 0 ? null : actualCostCents / orders;
            return new RoiRow(channelId, campaignId, name, leads, testDrives, orders,
                    conversionRate, cpl, cac, actualCostCents);
        }
    }
}
