# Notifications SMS et WhatsApp

Mbotaay conserve les rappels et confirmations dans l'application. Les canaux Twilio sont facultatifs et restent désactivés tant que leurs indicateurs ne sont pas activés.

## SMS

Configurer les variables d'environnement du backend :

```text
TWILIO_SMS_ENABLED=true
TWILIO_ACCOUNT_SID=AC...
TWILIO_AUTH_TOKEN=...
TWILIO_SMS_FROM=+...
NOTIFICATION_DEFAULT_COUNTRY_CODE=221
```

## WhatsApp

```text
TWILIO_WHATSAPP_ENABLED=true
TWILIO_ACCOUNT_SID=AC...
TWILIO_AUTH_TOKEN=...
TWILIO_WHATSAPP_FROM=+...
TWILIO_WHATSAPP_CONTENT_SID=HX...
NOTIFICATION_DEFAULT_COUNTRY_CODE=221
```

Le modèle Twilio WhatsApp doit être approuvé et contenir deux variables de corps consécutives : `{{1}}` pour le titre et `{{2}}` pour le message. L'adaptateur envoie `ContentSid` et `ContentVariables`, conformément aux règles Twilio pour les modèles WhatsApp hors fenêtre de conversation.

Les membres doivent avoir activé le canal dans « Mon espace ». Les numéros locaux sont préfixés par `NOTIFICATION_DEFAULT_COUNTRY_CODE`; les numéros internationaux peuvent être enregistrés en E.164 (`+...`). L'outbox réessaie les erreurs temporaires jusqu'à six fois et annule les messages devenus vieux de plus de sept jours. Les identifiants Twilio doivent rester dans l'environnement du serveur et ne doivent pas être inscrits dans le dépôt.

Docker Compose transmet les variables Twilio documentées dans `.env.example` au backend. Les canaux restent désactivés par défaut ; si un canal est activé sans SID ou token Twilio, le backend refuse de démarrer pour éviter de laisser les notifications échouer silencieusement. Un expéditeur manquant ou un Content SID WhatsApp absent provoque également un échec au démarrage.

L'outbox est désactivable avec `NOTIFICATION_OUTBOX_CRON=-`. Le rappel in-app quotidien reste piloté séparément par `INSTALLMENT_REMINDERS_CRON`.
