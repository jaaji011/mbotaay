package sn.mbotaay.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Payment;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Permission;
import sn.mbotaay.security.PermissionResolver;
import sn.mbotaay.web.Dtos.SearchResult;

@Service
public class GlobalSearchService {
    private static final int PER_GROUP = 5;

    private final MemberRepository members;
    private final TontineRepository tontines;
    private final PaymentRepository payments;
    private final LedgerRepository ledger;
    private final PermissionResolver permissions;

    public GlobalSearchService(MemberRepository members, TontineRepository tontines,
            PaymentRepository payments, LedgerRepository ledger, PermissionResolver permissions) {
        this.members = members;
        this.tontines = tontines;
        this.payments = payments;
        this.ledger = ledger;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public List<SearchResult> search(String rawQuery, AuthPrincipal actor) {
        if (rawQuery == null || rawQuery.trim().length() < 2) return List.of();
        String term = rawQuery.trim().substring(0, Math.min(rawQuery.trim().length(), 80)).toLowerCase(Locale.ROOT);
        String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var grants = permissions.resolve(actor.userId(), actor.organizationId(), actor.role());
        var page = PageRequest.of(0, PER_GROUP);
        List<SearchResult> results = new ArrayList<>();

        if (grants.contains(Permission.MEMBER_READ)) {
            for (Member member : members.globalSearch(like, MemberStatus.ARCHIVED, page)) {
                results.add(new SearchResult("MEMBER", member.getFirstName() + " " + member.getLastName(),
                        member.getMemberNumber() + " · " + member.getPhone(), "/membres?search=" + encode(term)));
            }
        }
        if (grants.contains(Permission.TONTINE_READ)) {
            for (Tontine tontine : tontines.globalSearch(like, page)) {
                results.add(new SearchResult("TONTINE", tontine.getName(), tontine.getType().name() + " · " + tontine.getStatus().name(),
                        "/tontines/" + tontine.getId()));
            }
        }
        if (grants.contains(Permission.PAYMENT_RECORD) || grants.contains(Permission.PAYMENT_CONFIRM)) {
            for (Payment payment : payments.globalSearch(like, page)) {
                String ref = payment.getReceiptNumber() != null ? payment.getReceiptNumber() : payment.getProviderRef();
                results.add(new SearchResult("PAYMENT", ref == null ? "Paiement" : ref,
                        payment.getStatus().name() + " · " + payment.getAmountXof() + " FCFA", "/cotisations"));
            }
        }
        if (grants.contains(Permission.LEDGER_READ)) {
            for (LedgerEntry entry : ledger.globalSearch(like, page)) {
                results.add(new SearchResult("LEDGER", entry.getReference(),
                        (entry.getDescription() == null ? entry.getEntryType().name() : entry.getDescription())
                                + " · " + entry.getAmountXof() + " FCFA", "/journal"));
            }
        }
        return results;
    }

    private String encode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }
}
