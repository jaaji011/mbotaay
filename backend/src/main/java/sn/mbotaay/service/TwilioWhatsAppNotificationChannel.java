package sn.mbotaay.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import sn.mbotaay.repo.MemberRepository;

@Component
@ConditionalOnProperty(prefix="app.notifications.twilio",name="whatsapp-enabled",havingValue="true")
public class TwilioWhatsAppNotificationChannel implements NotificationChannel {
    private final TwilioMessageSender sender;private final MemberRepository members;private final ObjectMapper json;
    private final String from;private final String contentSid;private final String countryCode;
    public TwilioWhatsAppNotificationChannel(TwilioMessageSender sender,MemberRepository members,ObjectMapper json,
            @Value("${app.notifications.twilio.whatsapp-from}") String from,
            @Value("${app.notifications.twilio.whatsapp-content-sid}") String contentSid,
            @Value("${app.notifications.default-country-code:221}") String countryCode){
        if(from.isBlank()||contentSid.isBlank())throw new IllegalStateException("TWILIO_WHATSAPP_FROM et TWILIO_WHATSAPP_CONTENT_SID sont requis quand WHATSAPP_ENABLED=true.");
        this.sender=sender;this.members=members;this.json=json;this.from=from;this.contentSid=contentSid;this.countryCode=countryCode;
    }
    @Override public Type type(){return Type.WHATSAPP;}
    @Override public void deliver(NotificationMessage message){
        var member=members.findById(message.memberId()).orElseThrow(()->new PermanentNotificationException("Fiche membre introuvable."));
        try {
            String variables=json.writeValueAsString(Map.of("1",message.title(),"2",message.body()));
            sender.sendTemplate("whatsapp:"+TwilioPhoneAddress.e164(member.getPhone(),countryCode),
                    "whatsapp:"+TwilioPhoneAddress.e164(from,countryCode),contentSid,variables);
        } catch(JsonProcessingException e){throw new IllegalStateException("Impossible de formater le modèle WhatsApp.",e);}
    }
}
