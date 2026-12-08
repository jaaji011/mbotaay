package sn.mbotaay.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import sn.mbotaay.repo.MemberRepository;

@Component
@ConditionalOnProperty(prefix="app.notifications.twilio",name="sms-enabled",havingValue="true")
public class TwilioSmsNotificationChannel implements NotificationChannel {
    private final TwilioMessageSender sender;private final MemberRepository members;
    private final String from;private final String countryCode;
    public TwilioSmsNotificationChannel(TwilioMessageSender sender,MemberRepository members,
            @Value("${app.notifications.twilio.sms-from}") String from,
            @Value("${app.notifications.default-country-code:221}") String countryCode){
        if(from.isBlank())throw new IllegalStateException("TWILIO_SMS_FROM est requis quand SMS_ENABLED=true.");
        this.sender=sender;this.members=members;this.from=from;this.countryCode=countryCode;
    }
    @Override public Type type(){return Type.SMS;}
    @Override public void deliver(NotificationMessage message){
        var member=members.findById(message.memberId()).orElseThrow(()->new PermanentNotificationException("Fiche membre introuvable."));
        sender.send(TwilioPhoneAddress.e164(member.getPhone(),countryCode),from,message.title()+" — "+message.body());
    }
}
