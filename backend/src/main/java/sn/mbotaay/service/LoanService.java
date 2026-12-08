package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LoanStatus;
import sn.mbotaay.domain.Enums.LoanType;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.Enums.RepaymentStatus;
import sn.mbotaay.domain.LoanContract;
import sn.mbotaay.domain.LoanRepayment;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.LoanContractRepository;
import sn.mbotaay.repo.LoanRepaymentRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;
import sn.mbotaay.tenant.TenantContext;

@Service
public class LoanService {
    public record LoanView(UUID id, LoanType loanType, FundScope fundScope, LedgerAccount accountType, UUID tontineId, String tontineName,
                           UUID memberId, String memberName, String counterpartyName, long principalXof,
                           long repaidXof, long outstandingXof, String purpose, LocalDate dueDate,
                           LoanStatus status, UUID createdBy, String createdByName, UUID validatedBy,
                           String validatedByName, Instant createdAt, Instant validatedAt) {}
    public record RepaymentView(UUID id, UUID loanId, long amountXof, RepaymentStatus status,
                                UUID createdBy, UUID validatedBy, Instant createdAt, Instant validatedAt) {}

    private final LoanContractRepository loans;
    private final LoanRepaymentRepository repayments;
    private final TontineRepository tontines;
    private final MemberRepository members;
    private final LedgerRepository ledger;
    private final UserRepository users;
    private final AuditService audit;
    private final EntityManager em;
    public LoanService(LoanContractRepository loans,LoanRepaymentRepository repayments,TontineRepository tontines,
                       MemberRepository members,LedgerRepository ledger,UserRepository users,AuditService audit,EntityManager em) {
        this.loans=loans;this.repayments=repayments;this.tontines=tontines;this.members=members;this.ledger=ledger;this.users=users;this.audit=audit;this.em=em;
    }

    @Transactional(readOnly=true)
    public List<LoanView> list() { return loanViews(loans.findTop500ByOrderByCreatedAtDesc()); }

    @Transactional
    public LoanView create(LoanType type,FundScope scope,LedgerAccount accountType,UUID tontineId,UUID memberId,String counterparty,
                           long principal,String purpose,LocalDate dueDate,AuthPrincipal actor) {
        if(principal<=0)throw new BusinessRuleException("Le montant doit être positif.");
        String p=required(purpose,2,500,"Le motif doit contenir de 2 à 500 caractères.");
        if(scope==FundScope.TONTINE) {
            if(tontineId==null)throw new BusinessRuleException("Choisissez la tontine concernée.");
            Tontine t=tontines.findById(tontineId).orElseThrow(()->new NotFoundException("Tontine introuvable"));
            if(t.getStatus()==sn.mbotaay.domain.Enums.TontineStatus.CLOSED)throw new BusinessRuleException("La tontine est clôturée.");
        } else if(tontineId!=null)throw new BusinessRuleException("Une opération générale ne doit pas désigner de tontine.");
        if(type==LoanType.MEMBER_LOAN) {
            if(memberId==null||counterparty!=null)throw new BusinessRuleException("Choisissez le membre bénéficiaire du prêt.");
            Member m=members.findById(memberId).orElseThrow(()->new NotFoundException("Membre introuvable"));
            if(m.getStatus()!=sn.mbotaay.domain.Enums.MemberStatus.ACTIVE)throw new BusinessRuleException("Le bénéficiaire doit être un membre actif.");
        } else {
            if(memberId!=null)throw new BusinessRuleException("Un financement externe ne peut pas désigner un membre.");
            counterparty=required(counterparty,2,160,"Indiquez le nom du prêteur ou de l'organisme financeur.");
        }
        LoanContract loan=new LoanContract();loan.setLoanType(type);loan.setFundScope(scope);loan.setTontineId(tontineId);
        loan.setAccountType(accountType);loan.setMemberId(memberId);loan.setCounterpartyName(counterparty);loan.setPrincipalXof(principal);loan.setPurpose(p);
        loan.setDueDate(dueDate);loan.setCreatedBy(actor.userId());loan.setStatus(LoanStatus.PENDING_VALIDATION);
        loans.saveAndFlush(loan);audit.log(actor,"LOAN_RECORDED","loan_contract",loan.getId(),details(loan));
        return loanView(loan);
    }

    @Transactional
    public LoanView validate(UUID id,AuthPrincipal actor) {
        LoanContract loan=lockLoan(id);requireStatus(loan,LoanStatus.PENDING_VALIDATION,"Ce dossier n'est plus en attente de validation.");
        if(loan.getCreatedBy().equals(actor.userId()))throw new BusinessRuleException("La validation doit être faite par une autre personne que l'auteur.");
        lockFund(loan);boolean memberLoan=loan.getLoanType()==LoanType.MEMBER_LOAN;
        Direction direction=memberLoan?Direction.OUT:Direction.IN;
        if(memberLoan)ensureBalance(loan,loan.getPrincipalXof());
        loan.setStatus(LoanStatus.ACTIVE);loan.setValidatedBy(actor.userId());loan.setValidatedAt(Instant.now());
        EntryType entry=loan.getLoanType()==LoanType.EXTERNAL_GRANT?EntryType.ADJUSTMENT:EntryType.LOAN;
        ledger.save(LedgerEntry.forLoan(loan.getFundScope(),loan.getAccountType(),loan.getTontineId(),entry,direction,loan.getPrincipalXof(),loan.getId(),loan.getMemberId(),null,null,
                ref(loan),loan.getLoanType()==LoanType.MEMBER_LOAN?"Prêt accordé à "+memberName(loan):"Financement externe reçu de "+loan.getCounterpartyName(),actor.userId()));
        audit.log(actor,"LOAN_VALIDATED","loan_contract",id,details(loan));return loanView(loan);
    }

    @Transactional
    public LoanView cancel(UUID id,String reason,AuthPrincipal actor) {
        LoanContract loan=lockLoan(id);requireStatus(loan,LoanStatus.PENDING_VALIDATION,"Seul un dossier en attente peut être annulé.");
        String note=required(reason,5,500,"Un motif d'au moins 5 caractères est obligatoire.");loan.setStatus(LoanStatus.CANCELLED);
        Map<String,Object>d=details(loan);d.put("reason",note);audit.log(actor,"LOAN_CANCELLED","loan_contract",id,d);return loanView(loan);
    }

    @Transactional
    public RepaymentView requestRepayment(UUID loanId,long amount,AuthPrincipal actor) {
        LoanContract loan=lockLoan(loanId);requireStatus(loan,LoanStatus.ACTIVE,"Ce prêt n'accepte plus de remboursements.");
        if(loan.getLoanType()==LoanType.EXTERNAL_GRANT)throw new BusinessRuleException("Un financement sous forme de don n'a pas de remboursement prévu.");
        if(amount<=0)throw new BusinessRuleException("Le montant doit être positif.");
        long outstanding=outstanding(loan);
        if(amount>outstanding)throw new BusinessRuleException("Le montant dépasse le solde restant ("+outstanding+" FCFA).");
        LoanRepayment r=new LoanRepayment();r.setLoanId(loanId);r.setAmountXof(amount);r.setCreatedBy(actor.userId());r.setStatus(RepaymentStatus.PENDING_VALIDATION);
        repayments.saveAndFlush(r);Map<String,Object>d=new HashMap<>();d.put("amountXof",amount);d.put("loanType",loan.getLoanType().name());
        audit.log(actor,"LOAN_REPAYMENT_RECORDED","loan_repayment",r.getId(),d);return repaymentView(r);
    }

    @Transactional
    public RepaymentView validateRepayment(UUID id,AuthPrincipal actor) {
        LoanRepayment r=repayments.findByIdForUpdate(id).orElseThrow(()->new NotFoundException("Remboursement introuvable"));
        LoanContract loan=lockLoan(r.getLoanId());requireStatus(loan,LoanStatus.ACTIVE,"Ce prêt n'est plus actif.");
        if(r.getStatus()!=RepaymentStatus.PENDING_VALIDATION)throw new BusinessRuleException("Ce remboursement n'est plus en attente.");
        if(r.getCreatedBy().equals(actor.userId()))throw new BusinessRuleException("La validation doit être faite par une autre personne que l'auteur.");
        lockFund(loan);long used=repayments.sumByLoanAndStatus(loan.getId(),RepaymentStatus.VALIDATED);
        if(r.getAmountXof()>loan.getPrincipalXof()-used)throw new BusinessRuleException("Le solde du prêt a changé ; vérifiez le montant du remboursement.");
        long pending=repayments.sumByLoanAndStatus(loan.getId(),RepaymentStatus.PENDING_VALIDATION);
        Direction direction=loan.getLoanType()==LoanType.MEMBER_LOAN?Direction.IN:Direction.OUT;
        if(direction==Direction.OUT)ensureBalance(loan,r.getAmountXof());
        r.setStatus(RepaymentStatus.VALIDATED);r.setValidatedBy(actor.userId());r.setValidatedAt(Instant.now());
        String reference="RBT-"+r.getId().toString().substring(0,8).toUpperCase(java.util.Locale.ROOT);
        ledger.save(LedgerEntry.forLoan(loan.getFundScope(),loan.getAccountType(),loan.getTontineId(),EntryType.REFUND,direction,r.getAmountXof(),loan.getId(),loan.getMemberId(),r.getId(),null,
                reference,"Remboursement — "+(loan.getLoanType()==LoanType.MEMBER_LOAN?memberName(loan):loan.getCounterpartyName()),actor.userId()));
        if(used+r.getAmountXof()>=loan.getPrincipalXof()&&pending<=r.getAmountXof())loan.setStatus(LoanStatus.REPAID);
        Map<String,Object>d=new HashMap<>();d.put("amountXof",r.getAmountXof());d.put("loanId",loan.getId().toString());d.put("status",r.getStatus().name());
        audit.log(actor,"LOAN_REPAYMENT_VALIDATED","loan_repayment",id,d);return repaymentView(r);
    }

    @Transactional
    public RepaymentView reverseRepayment(UUID id,String reason,AuthPrincipal actor) {
        LoanRepayment r=repayments.findByIdForUpdate(id).orElseThrow(()->new NotFoundException("Remboursement introuvable"));
        LoanContract loan=lockLoan(r.getLoanId());String note=required(reason,5,500,"Un motif d'au moins 5 caractères est obligatoire.");
        if(r.getStatus()!=RepaymentStatus.VALIDATED)throw new BusinessRuleException("Seul un remboursement validé peut être contrepassé.");
        LedgerEntry original=ledger.findFirstByLoanRepaymentIdAndEntryType(id,EntryType.REFUND).orElseThrow(()->new IllegalStateException("Écriture du remboursement introuvable."));
        Direction reverse=original.getDirection()==Direction.IN?Direction.OUT:Direction.IN;
        ledger.save(LedgerEntry.forLoan(loan.getFundScope(),loan.getAccountType(),loan.getTontineId(),EntryType.REVERSAL,reverse,r.getAmountXof(),loan.getId(),loan.getMemberId(),id,original.getId(),
                original.getReference()+"-REV","Contrepassation : "+note,actor.userId()));
        r.setStatus(RepaymentStatus.REVERSED);if(loan.getStatus()==LoanStatus.REPAID)loan.setStatus(LoanStatus.ACTIVE);
        Map<String,Object>d=new HashMap<>();d.put("reason",note);d.put("reversedEntryId",original.getId().toString());audit.log(actor,"LOAN_REPAYMENT_REVERSED","loan_repayment",id,d);
        return repaymentView(r);
    }

    @Transactional
    public RepaymentView cancelRepayment(UUID id,String reason,AuthPrincipal actor) {
        LoanRepayment r=repayments.findByIdForUpdate(id).orElseThrow(()->new NotFoundException("Remboursement introuvable"));
        LoanContract loan=lockLoan(r.getLoanId());if(r.getStatus()!=RepaymentStatus.PENDING_VALIDATION)throw new BusinessRuleException("Seul un remboursement en attente peut être annulé.");
        if(r.getCreatedBy().equals(actor.userId()))throw new BusinessRuleException("Le refus doit être décidé par une autre personne que l'auteur.");
        String note=required(reason,5,500,"Un motif d'au moins 5 caractères est obligatoire.");r.setStatus(RepaymentStatus.CANCELLED);
        Map<String,Object>d=new HashMap<>();d.put("reason",note);d.put("amountXof",r.getAmountXof());
        if(repayments.sumByLoanAndStatus(r.getLoanId(),RepaymentStatus.VALIDATED)>=loan.getPrincipalXof())loan.setStatus(LoanStatus.REPAID);
        audit.log(actor,"LOAN_REPAYMENT_CANCELLED","loan_repayment",id,d);return repaymentView(r);
    }

    @Transactional
    public LoanView reverseLoan(UUID id,String reason,AuthPrincipal actor) {
        LoanContract loan=lockLoan(id);if(loan.getStatus()!=LoanStatus.ACTIVE)throw new BusinessRuleException("Seul un prêt actif sans remboursement peut être contrepassé.");
        String note=required(reason,5,500,"Un motif d'au moins 5 caractères est obligatoire.");
        if(repayments.sumByLoanAndStatus(id,RepaymentStatus.VALIDATED)>0||repayments.sumByLoanAndStatus(id,RepaymentStatus.PENDING_VALIDATION)>0)
            throw new BusinessRuleException("Annulez ou contrepassez d'abord les remboursements de ce dossier.");
        lockFund(loan);LedgerEntry original=ledger.findFirstByLoanContractIdAndEntryType(id,loan.getLoanType()==LoanType.EXTERNAL_GRANT?EntryType.ADJUSTMENT:EntryType.LOAN)
                .orElseThrow(()->new IllegalStateException("Écriture initiale du prêt introuvable."));
        Direction direction=original.getDirection()==Direction.IN?Direction.OUT:Direction.IN;
        if(direction==Direction.OUT)ensureBalance(loan,original.getAmountXof());
        ledger.save(LedgerEntry.forLoan(loan.getFundScope(),loan.getAccountType(),loan.getTontineId(),EntryType.REVERSAL,direction,original.getAmountXof(),loan.getId(),loan.getMemberId(),null,original.getId(),
                original.getReference()+"-REV","Contrepassation : "+note,actor.userId()));
        loan.setStatus(LoanStatus.REVERSED);Map<String,Object>d=details(loan);d.put("reason",note);d.put("reversedEntryId",original.getId().toString());
        audit.log(actor,"LOAN_REVERSED","loan_contract",id,d);return loanView(loan);
    }

    @Transactional(readOnly=true)
    public List<RepaymentView> repayments(UUID loanId) { if(!loans.existsById(loanId))throw new NotFoundException("Dossier introuvable");return repayments.findByLoanIdOrderByCreatedAtDesc(loanId).stream().map(this::repaymentView).toList(); }

    private void lockFund(LoanContract l) {
        if(l.getFundScope()==FundScope.TONTINE){Tontine t=tontines.findByIdForUpdate(l.getTontineId()).orElseThrow(()->new NotFoundException("Tontine introuvable"));if(t.getStatus()==sn.mbotaay.domain.Enums.TontineStatus.CLOSED)throw new BusinessRuleException("Une tontine clôturée ne peut plus modifier ses fonds.");}
        else {UUID org=TenantContext.requireTenantId();em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:k,0))").setParameter("k","org-fund|"+org).getSingleResult();}
    }
    private void ensureBalance(LoanContract l,long amount) {
        long in=l.getFundScope()==FundScope.TONTINE?ledger.sumByTontineAndAccount(l.getTontineId(),l.getAccountType(),Direction.IN):ledger.sumByScopeAndAccount(FundScope.ORGANIZATION,l.getAccountType(),Direction.IN);
        long out=l.getFundScope()==FundScope.TONTINE?ledger.sumByTontineAndAccount(l.getTontineId(),l.getAccountType(),Direction.OUT):ledger.sumByScopeAndAccount(FundScope.ORGANIZATION,l.getAccountType(),Direction.OUT);
        long balance=in-out;if(balance<amount)throw new BusinessRuleException("Fonds insuffisants ("+balance+" FCFA disponibles).");
    }
    private long outstanding(LoanContract l) {return Math.max(0,l.getPrincipalXof()-repayments.sumByLoanAndStatus(l.getId(),RepaymentStatus.VALIDATED)-repayments.sumByLoanAndStatus(l.getId(),RepaymentStatus.PENDING_VALIDATION));}
    private LoanContract lockLoan(UUID id){return loans.findByIdForUpdate(id).orElseThrow(()->new NotFoundException("Dossier introuvable"));}
    private static void requireStatus(LoanContract l,LoanStatus s,String message){if(l.getStatus()!=s)throw new BusinessRuleException(message);}
    private static String required(String value,int min,int max,String error){if(value==null||value.trim().length()<min||value.trim().length()>max)throw new BusinessRuleException(error);return value.trim();}
    private static String ref(LoanContract l){return (l.getLoanType()==LoanType.MEMBER_LOAN?"PRET-":"FIN-")+l.getId().toString().substring(0,8).toUpperCase(java.util.Locale.ROOT);}
    private String memberName(LoanContract l){return members.findById(l.getMemberId()).map(m->m.getFirstName()+" "+m.getLastName()).orElse("?");}
    private static Map<String,Object> details(LoanContract l){Map<String,Object>d=new HashMap<>();d.put("type",l.getLoanType().name());d.put("scope",l.getFundScope().name());d.put("accountType",l.getAccountType().name());d.put("tontineId",l.getTontineId()==null?null:l.getTontineId().toString());d.put("memberId",l.getMemberId()==null?null:l.getMemberId().toString());d.put("counterparty",l.getCounterpartyName());d.put("principalXof",l.getPrincipalXof());d.put("status",l.getStatus().name());return d;}
    private RepaymentView repaymentView(LoanRepayment r){return new RepaymentView(r.getId(),r.getLoanId(),r.getAmountXof(),r.getStatus(),r.getCreatedBy(),r.getValidatedBy(),r.getCreatedAt(),r.getValidatedAt());}
    private LoanView loanView(LoanContract l){String tn=l.getTontineId()==null?null:tontines.findById(l.getTontineId()).map(Tontine::getName).orElse("?");String mn=l.getMemberId()==null?null:memberName(l);Map<UUID,String> names=users.findAllById(java.util.stream.Stream.of(l.getCreatedBy(),l.getValidatedBy()).filter(java.util.Objects::nonNull).toList()).stream().collect(Collectors.toMap(AppUser::getId,AppUser::getFullName));long repaid=repayments.sumByLoanAndStatus(l.getId(),RepaymentStatus.VALIDATED);return new LoanView(l.getId(),l.getLoanType(),l.getFundScope(),l.getAccountType(),l.getTontineId(),tn,l.getMemberId(),mn,l.getCounterpartyName(),l.getPrincipalXof(),repaid,Math.max(0,l.getPrincipalXof()-repaid),l.getPurpose(),l.getDueDate(),l.getStatus(),l.getCreatedBy(),names.get(l.getCreatedBy()),l.getValidatedBy(),names.get(l.getValidatedBy()),l.getCreatedAt(),l.getValidatedAt());}
    private List<LoanView> loanViews(List<LoanContract> list){return list.stream().map(this::loanView).toList();}
}
