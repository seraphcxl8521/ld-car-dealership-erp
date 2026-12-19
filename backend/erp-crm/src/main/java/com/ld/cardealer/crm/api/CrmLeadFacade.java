package com.ld.cardealer.crm.api;

import com.ld.cardealer.crm.application.CrmAcquisitionService;
import org.springframework.stereotype.Service;

@Service
public class CrmLeadFacade {

    public record LeadAttribution(long leadId, long customerId, Long channelId, Long campaignId,
                                  Long referrerCustomerId) {
    }

    private final CrmAcquisitionService acquisitionService;

    public CrmLeadFacade(CrmAcquisitionService acquisitionService) {
        this.acquisitionService = acquisitionService;
    }

    public LeadAttribution resolveForOrder(long leadId) {
        CrmAcquisitionService.LeadAttribution attribution = acquisitionService.resolveForOrder(leadId);
        return new LeadAttribution(attribution.leadId(), attribution.customerId(),
                attribution.channelId(), attribution.campaignId(), attribution.referrerCustomerId());
    }

    public void markConverted(long leadId, long orderId) {
        acquisitionService.markConverted(leadId, orderId);
    }
}
