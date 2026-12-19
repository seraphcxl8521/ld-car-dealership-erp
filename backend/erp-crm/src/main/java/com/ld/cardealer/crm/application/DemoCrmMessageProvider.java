package com.ld.cardealer.crm.application;

import org.springframework.stereotype.Service;

@Service
public class DemoCrmMessageProvider implements CrmMessageProvider {

    @Override
    public SendResult send(MessageCommand command) {
        return new SendResult("SENT", "DEMO-" + command.channel() + "-" + command.touchLogId(), null);
    }
}
