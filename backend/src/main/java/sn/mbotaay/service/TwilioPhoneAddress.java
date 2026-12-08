package sn.mbotaay.service;

final class TwilioPhoneAddress {
    private TwilioPhoneAddress() {}
    static String e164(String phone,String defaultCountryCode) {
        if(phone==null||phone.isBlank())throw new PermanentNotificationException("Le membre n'a pas de numéro de téléphone.");
        String value=phone.trim().replaceAll("[\\s().-]","");
        if(value.startsWith("00"))value="+"+value.substring(2);
        else if(!value.startsWith("+"))value="+"+defaultCountryCode+value.replaceFirst("^0+","");
        if(!value.matches("^\\+[1-9][0-9]{7,14}$"))throw new PermanentNotificationException("Le numéro du membre n'est pas au format international E.164.");
        return value;
    }
}
