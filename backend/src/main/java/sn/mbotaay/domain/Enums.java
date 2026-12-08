package sn.mbotaay.domain;

/** Énumérations métier (stockées en texte, alignées sur les contraintes CHECK du schéma SQL). */
public final class Enums {
    private Enums() {}

    public enum OrgStatus { ACTIVE, SUSPENDED }
    public enum UserStatus { ACTIVE, DISABLED }
    public enum MemberStatus { ACTIVE, SUSPENDED, RESIGNED, EXCLUDED, ARCHIVED }
    public enum TontineType { ROTATIVE, DAILY, WEEKLY, MONTHLY, SAVINGS, FIXED, VARIABLE, SPECIAL, MIXED }
    public enum Frequency { DAILY, WEEKLY, MONTHLY, YEARLY, FREE }
    public enum TontineStatus { DRAFT, ACTIVE, SUSPENDED, CLOSED }
    public enum RotationMode { MANUAL, AUTO }
    public enum ParticipantStatus { ACTIVE, LEFT }
    public enum InstallmentStatus { PENDING, PARTIAL, PAID, CANCELLED }
    public enum PayoutStatus { PLANNED, PENDING_VALIDATION, VALIDATED, PAID, CANCELLED }
    public enum ExpenseStatus { PENDING_VALIDATION, VALIDATED, REVERSED, CANCELLED }
    public enum LoanType { MEMBER_LOAN, EXTERNAL_LOAN, EXTERNAL_GRANT }
    public enum LoanStatus { PENDING_VALIDATION, ACTIVE, REPAID, REVERSED, CANCELLED }
    public enum RepaymentStatus { PENDING_VALIDATION, VALIDATED, REVERSED, CANCELLED }
    public enum PaymentMethod { CASH, WAVE, ORANGE_MONEY, FREE_MONEY }
    public enum ConfirmationSource { MANUAL, OPERATOR_WEBHOOK, RECONCILIATION }
    public enum PaymentStatus { PENDING_VERIFICATION, CONFIRMED, REVERSED, FAILED }
    public enum PenaltyStatus { PROPOSED, APPLIED, EXEMPTION_REQUESTED, EXEMPTED }
    public enum EntryType { CONTRIBUTION, PENALTY, PAYOUT, EXPENSE, LOAN, REFUND, ADJUSTMENT, REVERSAL }
    public enum Direction { IN, OUT }
    public enum FundScope { TONTINE, ORGANIZATION }
    public enum LedgerAccount { CASH, BANK, MOBILE_MONEY }
    public enum PenaltyExemptionStatus { PENDING, APPROVED, REJECTED }
    public enum NotificationDeliveryStatus { PENDING, SENT, FAILED, CANCELLED }
}
