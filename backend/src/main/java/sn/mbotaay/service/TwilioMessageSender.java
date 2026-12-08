package sn.mbotaay.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/** Client minimal du Messages API Twilio ; le bean est absent sans identifiants. */
@Service
public class TwilioMessageSender {
    private final String accountSid;
    private final String authToken;
    private final RestClient client;

    public TwilioMessageSender(@Value("${app.notifications.twilio.account-sid}") String accountSid,
                               @Value("${app.notifications.twilio.auth-token}") String authToken,
                               @Value("${app.notifications.twilio.sms-enabled:false}") boolean smsEnabled,
                               @Value("${app.notifications.twilio.whatsapp-enabled:false}") boolean whatsappEnabled) {
        this.accountSid=accountSid;this.authToken=authToken;
        if ((smsEnabled || whatsappEnabled) && (accountSid.isBlank() || authToken.isBlank())) {
            throw new IllegalStateException("TWILIO_ACCOUNT_SID et TWILIO_AUTH_TOKEN sont requis quand SMS ou WhatsApp est activé.");
        }
        SimpleClientHttpRequestFactory factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);factory.setReadTimeout(10000);
        this.client=RestClient.builder().baseUrl("https://api.twilio.com").requestFactory(factory).build();
    }

    public void send(String to,String from,String body) {
        MultiValueMap<String,String> form=new LinkedMultiValueMap<>();form.add("To",to);form.add("From",from);form.add("Body",body);
        post(form);
    }

    public void sendTemplate(String to,String from,String contentSid,String contentVariables) {
        MultiValueMap<String,String> form=new LinkedMultiValueMap<>();form.add("To",to);form.add("From",from);
        form.add("ContentSid",contentSid);form.add("ContentVariables",contentVariables);post(form);
    }

    private void post(MultiValueMap<String,String> form) {
        if(accountSid.isBlank()||authToken.isBlank())throw new PermanentNotificationException("Les identifiants Twilio ne sont pas configurés.");
        try {
            client.post().uri("/2010-04-01/Accounts/{sid}/Messages.json",accountSid)
                    .headers(headers->headers.setBasicAuth(accountSid,authToken)).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().is4xxClientError() && e.getStatusCode().value()!=429)
                throw new PermanentNotificationException("Twilio a refusé la demande (HTTP " + e.getStatusCode().value() + ").",e);
            throw e;
        }
    }
}
