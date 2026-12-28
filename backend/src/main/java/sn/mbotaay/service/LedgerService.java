package sn.mbotaay.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.List;
import java.util.Map;
import java.util.Collection;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

@Service
public class LedgerService {
    private static final int MAX_EXPORT_ROWS = 50000;
    private static final int MAX_PDF_ROWS = 2000;
    private static final DateTimeFormatter CSV_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Africa/Dakar"));
    public record EntryView(UUID id, Instant createdAt, LedgerAccount accountType, FundScope fundScope,
                            UUID tontineId, EntryType entryType, Direction direction, long amountXof,
                            String reference, String description, UUID memberId, UUID createdBy, UUID reversalOf) {
        static EntryView from(LedgerEntry e) {
            return new EntryView(e.getId(), e.getCreatedAt(), e.getAccountType(), e.getFundScope(), e.getTontineId(),
                    e.getEntryType(), e.getDirection(), e.getAmountXof(), e.getReference(), e.getDescription(),
                    e.getMemberId(), e.getCreatedBy(), e.getReversalOf());
        }
    }
    public record AccountBalance(LedgerAccount accountType, long balanceXof) {}
    public record JournalResponse(List<AccountBalance> balances, Page<EntryView> entries) {}

    private final LedgerRepository ledger;
    private final MemberRepository members;
    private final TontineRepository tontines;
    private final UserRepository users;
    public LedgerService(LedgerRepository ledger, MemberRepository members, TontineRepository tontines, UserRepository users) {
        this.ledger = ledger; this.members = members; this.tontines = tontines; this.users = users;
    }

    @Transactional(readOnly = true)
    public JournalResponse journal(LedgerAccount account, FundScope scope, UUID tontineId, EntryType type,
                                   Instant from, Instant to, int page, int size) {
        Specification<LedgerEntry> spec = filters(account, scope, tontineId, type, from, to);
        Page<EntryView> entries = ledger.findAll(spec, PageRequest.of(Math.max(0,page), Math.max(1,Math.min(size,100)), Sort.by(Sort.Direction.DESC,"createdAt")))
                .map(EntryView::from);
        List<AccountBalance> balances = java.util.Arrays.stream(LedgerAccount.values()).map(a -> {
            long incoming, outgoing;
            if (tontineId != null) {
                incoming = ledger.sumByTontineAndAccount(tontineId,a,Direction.IN);
                outgoing = ledger.sumByTontineAndAccount(tontineId,a,Direction.OUT);
            } else if (scope != null) {
                incoming = ledger.sumByScopeAndAccount(scope,a,Direction.IN); outgoing = ledger.sumByScopeAndAccount(scope,a,Direction.OUT);
            } else {
                incoming = ledger.sumByAccount(a,Direction.IN); outgoing = ledger.sumByAccount(a,Direction.OUT);
            }
            return new AccountBalance(a,incoming-outgoing);
        }).toList();
        return new JournalResponse(balances,entries);
    }

    @Transactional(readOnly = true)
    public byte[] exportCsv(LedgerAccount account, FundScope scope, UUID tontineId, EntryType type,
                            Instant from, Instant to) {
        Specification<LedgerEntry> spec = filters(account, scope, tontineId, type, from, to);
        Page<LedgerEntry> page = ledger.findAll(spec, PageRequest.of(0, MAX_EXPORT_ROWS,
                Sort.by(Sort.Direction.DESC, "createdAt")));
        if (page.getTotalElements() > MAX_EXPORT_ROWS) {
            throw new BusinessRuleException("L'export dépasse 50 000 lignes. Réduisez la période ou choisissez une tontine.");
        }
        Map<UUID,String> tontineNames = names(withExtra(page.getContent().stream().map(LedgerEntry::getTontineId).toList(),tontineId), tontines::findAllById, Tontine::getName);
        Map<UUID,String> memberNames = names(page.getContent().stream().map(LedgerEntry::getMemberId).toList(), members::findAllById, m -> m.getFirstName()+" "+m.getLastName());
        Map<UUID,String> authorNames = names(page.getContent().stream().map(LedgerEntry::getCreatedBy).toList(), users::findAllById, AppUser::getFullName);
        StringBuilder csv = new StringBuilder("\uFEFFDate (Dakar);Caisse;Compte;Tontine;Opération;Sens;Montant (XOF);Référence;Détail;Membre;Auteur;Écriture d'origine (ID)\r\n");
        for (LedgerEntry entry : page.getContent()) {
            appendRow(csv, CSV_DATE.format(entry.getCreatedAt()),
                    entry.getFundScope() == FundScope.ORGANIZATION ? "Générale" : "Tontine",
                    accountLabel(entry.getAccountType()), label(tontineNames, entry.getTontineId()),
                    typeLabel(entry.getEntryType()), entry.getDirection() == Direction.IN ? "Entrée" : "Sortie",
                    Long.toString(entry.getAmountXof()), entry.getReference(), entry.getDescription(),
                    label(memberNames, entry.getMemberId()), label(authorNames, entry.getCreatedBy()),
                    entry.getReversalOf() == null ? "" : entry.getReversalOf().toString());
        }
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public byte[] exportExcel(LedgerAccount account, FundScope scope, UUID tontineId, EntryType type,
                              Instant from, Instant to) {
        Page<LedgerEntry> page = ledger.findAll(filters(account, scope, tontineId, type, from, to),
                PageRequest.of(0, MAX_EXPORT_ROWS, Sort.by(Sort.Direction.DESC, "createdAt")));
        if (page.getTotalElements() > MAX_EXPORT_ROWS) {
            throw new BusinessRuleException("L'export Excel dépasse 50 000 lignes. Réduisez la période ou choisissez une tontine.");
        }
        Map<UUID,String> tontineNames = names(withExtra(page.getContent().stream().map(LedgerEntry::getTontineId).toList(),tontineId), tontines::findAllById, Tontine::getName);
        Map<UUID,String> memberNames = names(page.getContent().stream().map(LedgerEntry::getMemberId).toList(), members::findAllById, m -> m.getFirstName()+" "+m.getLastName());
        Map<UUID,String> authorNames = names(page.getContent().stream().map(LedgerEntry::getCreatedBy).toList(), users::findAllById, AppUser::getFullName);
        List<String> headers = List.of("Date (Dakar)", "Caisse", "Compte", "Tontine", "Opération", "Sens", "Montant (XOF)", "Référence", "Détail", "Membre", "Auteur", "Écriture d'origine (ID)");
        List<List<String>> rows = new java.util.ArrayList<>();
        rows.add(headers);
        for (LedgerEntry e : page.getContent()) {
            rows.add(List.of(CSV_DATE.format(e.getCreatedAt()), e.getFundScope() == FundScope.ORGANIZATION ? "Générale" : "Tontine",
                    accountLabel(e.getAccountType()), label(tontineNames, e.getTontineId()),
                    typeLabel(e.getEntryType()), e.getDirection() == Direction.IN ? "Entrée" : "Sortie",
                    Long.toString(e.getAmountXof()), e.getReference(), e.getDescription() == null ? "" : e.getDescription(),
                    label(memberNames, e.getMemberId()), label(authorNames, e.getCreatedBy()),
                    e.getReversalOf() == null ? "" : e.getReversalOf().toString()));
        }
        return Xlsx.render(rows);
    }

    @Transactional(readOnly = true)
    public byte[] exportPdf(LedgerAccount account, FundScope scope, UUID tontineId, EntryType type,
                            Instant from, Instant to) {
        Page<LedgerEntry> page = ledger.findAll(filters(account, scope, tontineId, type, from, to),
                PageRequest.of(0, MAX_PDF_ROWS, Sort.by(Sort.Direction.DESC, "createdAt")));
        if (page.getTotalElements() > MAX_PDF_ROWS) {
            throw new BusinessRuleException("Le rapport PDF est limité à 2 000 lignes. Réduisez la période ou choisissez une tontine.");
        }
        List<String> lines = new java.util.ArrayList<>();
        Map<UUID,String> tontineNames = names(withExtra(page.getContent().stream().map(LedgerEntry::getTontineId).toList(),tontineId), tontines::findAllById, Tontine::getName);
        Map<UUID,String> memberNames = names(page.getContent().stream().map(LedgerEntry::getMemberId).toList(), members::findAllById, m -> m.getFirstName()+" "+m.getLastName());
        lines.add("RAPPORT DU GRAND LIVRE FINANCIER");
        lines.add("Généré le " + CSV_DATE.format(Instant.now()) + " (heure de Dakar) · " + page.getTotalElements() + " écriture(s)");
        lines.add("Filtres : compte " + (account == null ? "tous" : accountLabel(account)) + " · caisse " + (scope == null ? "toutes" : scope == FundScope.ORGANIZATION ? "générale" : "tontine")
                + (tontineId == null ? "" : " · tontine " + label(tontineNames, tontineId)) + " · opération " + (type == null ? "toutes" : typeLabel(type))
                + " · du " + (from == null ? "—" : CSV_DATE.format(from)) + " au " + (to == null ? "—" : CSV_DATE.format(to)));
        long incoming = page.getContent().stream().filter(e -> e.getDirection() == Direction.IN).mapToLong(LedgerEntry::getAmountXof).sum();
        long outgoing = page.getContent().stream().filter(e -> e.getDirection() == Direction.OUT).mapToLong(LedgerEntry::getAmountXof).sum();
        lines.add("Total entrées : " + money(incoming) + " · total sorties : " + money(outgoing) + " · solde net : " + money(incoming - outgoing));
        lines.add(" ");
        lines.add("DATE (DAKAR)       COMPTE         OPÉRATION          SENS     MONTANT XOF     RÉFÉRENCE");
        lines.add("----------------------------------------------------------------------------------------------");
        for (LedgerEntry e : page.getContent()) {
            String row = String.format(java.util.Locale.ROOT, "%-19s %-14s %-18s %-7s %12s  %s",
                    CSV_DATE.format(e.getCreatedAt()), accountLabel(e.getAccountType()), typeLabel(e.getEntryType()),
                    e.getDirection() == Direction.IN ? "Entrée" : "Sortie", money(e.getAmountXof()), e.getReference());
            lines.add(row);
            if(e.getTontineId()!=null) lines.add("   Tontine : "+label(tontineNames,e.getTontineId()));
            if(e.getMemberId()!=null) lines.add("   Membre : "+label(memberNames,e.getMemberId()));
            if (e.getDescription() != null && !e.getDescription().isBlank()) lines.add("   Détail : " + e.getDescription());
        }
        if (page.getContent().isEmpty()) lines.add("Aucune écriture ne correspond aux filtres.");
        lines.add(" ");
        lines.add("Document généré électroniquement par Mbotaay.");
        return MinimalPdf.render(lines);
    }

    private static String money(long value) { return String.format(java.util.Locale.FRANCE, "%,d", value).replace('\u202f', ' '); }

    private static <T> Map<UUID,String> names(Collection<UUID> ids, Function<Iterable<UUID>,List<T>> loader, Function<T,String> name) {
        List<UUID> uniqueIds=ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if(uniqueIds.isEmpty()) return Map.of();
        return loader.apply(uniqueIds).stream().collect(Collectors.toMap(
                value -> {
                    if(value instanceof Member member) return member.getId();
                    if(value instanceof Tontine tontine) return tontine.getId();
                    return ((AppUser)value).getId();
                }, name, (first,ignored)->first));
    }

    private static List<UUID> withExtra(Collection<UUID> ids, UUID extra) {
        if(extra==null) return List.copyOf(ids);
        var result=new java.util.ArrayList<>(ids); result.add(extra); return result;
    }

    private static String label(Map<UUID,String> names, UUID id) { return id == null ? "" : names.getOrDefault(id,"Membre ou tontine archivé(e)"); }

    /** Générateur XLSX OpenXML minimal : chaînes littérales, filtre automatique et en-tête figé. */
    private static final class Xlsx {
        private static byte[] render(List<List<String>> rows) {
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
                    put(zip, "[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
                    put(zip, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
                    put(zip, "xl/workbook.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Grand livre\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
                    put(zip, "xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
                    StringBuilder sheet = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><sheetData>");
                    for (int r = 0; r < rows.size(); r++) {
                        sheet.append("<row r=\"").append(r + 1).append("\">");
                        List<String> row = rows.get(r);
                        for (int c = 0; c < row.size(); c++) {
                            String reference = column(c + 1) + (r + 1); String value = row.get(c);
                            if (r > 0 && c == 6) {
                                sheet.append("<c r=\"").append(reference).append("\"><v>").append(value).append("</v></c>");
                            } else {
                                sheet.append("<c r=\"").append(reference).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                                        .append(xml(value)).append("</t></is></c>");
                            }
                        }
                        sheet.append("</row>");
                    }
                    sheet.append("</sheetData><autoFilter ref=\"A1:L").append(rows.size()).append("\"/></worksheet>");
                    put(zip, "xl/worksheets/sheet1.xml", sheet.toString());
                }
                return bytes.toByteArray();
            } catch (IOException e) { throw new IllegalStateException("Impossible de générer le fichier Excel.", e); }
        }
        private static void put(ZipOutputStream zip, String name, String value) throws IOException {
            zip.putNextEntry(new ZipEntry(name)); zip.write(value.getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
        }
        private static String column(int value) {
            StringBuilder result = new StringBuilder();
            while (value > 0) { value--; result.insert(0, (char)('A' + value % 26)); value /= 26; }
            return result.toString();
        }
        private static String xml(String value) {
            return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace("\"", "&quot;").replace("'", "&apos;");
        }
    }

    /** PDF A4 paysage, paginé automatiquement. */
    private static final class MinimalPdf {
        private static byte[] render(List<String> lines) {
            try {
                List<List<String>> pages = new java.util.ArrayList<>();
                List<String> current = new java.util.ArrayList<>();
                for (String line : lines) {
                    String remaining = line == null ? "" : line;
                    do {
                        int cut = Math.min(remaining.length(), 145);
                        current.add(remaining.substring(0, cut)); remaining = remaining.substring(cut);
                        if (current.size() >= 36) { pages.add(current); current = new java.util.ArrayList<>(); }
                    } while (!remaining.isEmpty());
                }
                if (!current.isEmpty()) pages.add(current);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                out.write(bytes("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n"));
                List<Integer> offsets = new java.util.ArrayList<>();
                int pageCount = pages.size(); int fontId = 3 + pageCount * 2;
                List<byte[]> objects = new java.util.ArrayList<>();
                objects.add(bytes("<< /Type /Catalog /Pages 2 0 R >>"));
                StringBuilder kids = new StringBuilder();
                for (int i = 0; i < pageCount; i++) kids.append(3 + i * 2).append(" 0 R ");
                objects.add(bytes("<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>"));
                for (int i = 0; i < pageCount; i++) {
                    int pageId = 3 + i * 2, contentId = pageId + 1;
                    objects.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 842 595] /Resources << /Font << /F1 " + fontId + " 0 R >> >> /Contents " + contentId + " 0 R >>"));
                    StringBuilder stream = new StringBuilder("BT\n/F1 8 Tf\n30 565 Td\n11 TL\n");
                    for (int j = 0; j < pages.get(i).size(); j++) {
                        if (i == 0 && j == 0) stream.append("/F1 15 Tf\n");
                        else if (i == 0 && j == 1) stream.append("/F1 8 Tf\n");
                        stream.append('(').append(pdfString(pages.get(i).get(j))).append(") Tj\nT*\n");
                    }
                    stream.append("ET\nBT\n/F1 8 Tf\n790 18 Td\n(").append(i + 1).append(" / ").append(pageCount).append(") Tj\nET\n");
                    byte[] content = stream.toString().getBytes(StandardCharsets.ISO_8859_1);
                    objects.add(concat(bytes("<< /Length " + content.length + " >>\nstream\n"), content, bytes("endstream")));
                }
                objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));
                for (int i = 0; i < objects.size(); i++) {
                    offsets.add(out.size()); out.write(bytes((i + 1) + " 0 obj\n")); out.write(objects.get(i)); out.write(bytes("\nendobj\n"));
                }
                int xref = out.size(); out.write(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
                for (int offset : offsets) out.write(bytes(String.format(java.util.Locale.ROOT, "%010d 00000 n \n", offset)));
                out.write(bytes("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n"));
                return out.toByteArray();
            } catch (IOException e) { throw new IllegalStateException("Impossible de générer le rapport PDF.", e); }
        }
        private static String pdfString(String value) {
            StringBuilder encoded = new StringBuilder();
            for (byte item : value.getBytes(StandardCharsets.ISO_8859_1)) { int b = item & 0xff;
                if (b == '(' || b == ')' || b == '\\') encoded.append('\\').append((char)b);
                else if (b < 32 || b > 126) encoded.append('\\').append(String.format(java.util.Locale.ROOT, "%03o", b));
                else encoded.append((char)b);
            }
            return encoded.toString();
        }
        private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.ISO_8859_1); }
        private static byte[] concat(byte[]... arrays) { ByteArrayOutputStream out = new ByteArrayOutputStream(); for (byte[] a : arrays) try { out.write(a); } catch (IOException e) { throw new IllegalStateException(e); } return out.toByteArray(); }
    }

    private Specification<LedgerEntry> filters(LedgerAccount account, FundScope scope, UUID tontineId, EntryType type,
                                                 Instant from, Instant to) {
        if (scope == FundScope.ORGANIZATION && tontineId != null) throw new IllegalArgumentException("Une tontine ne peut pas être choisie pour la caisse générale.");
        Specification<LedgerEntry> spec = (root, query, cb) -> cb.conjunction();
        if (account != null) spec = spec.and((r,q,cb) -> cb.equal(r.get("accountType"), account));
        if (scope != null) spec = spec.and((r,q,cb) -> cb.equal(r.get("fundScope"), scope));
        if (tontineId != null) spec = spec.and((r,q,cb) -> cb.equal(r.get("tontineId"), tontineId));
        if (type != null) spec = spec.and((r,q,cb) -> cb.equal(r.get("entryType"), type));
        if (from != null) spec = spec.and((r,q,cb) -> cb.greaterThanOrEqualTo(r.get("createdAt"), from));
        if (to != null) spec = spec.and((r,q,cb) -> cb.lessThan(r.get("createdAt"), to));
        return spec;
    }

    private static void appendRow(StringBuilder csv, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) csv.append(';');
            String value = cells[i] == null ? "" : cells[i];
            if (value.stripLeading().matches("^[=+@\\-].*")) value = "'" + value;
            csv.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        csv.append("\r\n");
    }

    private static String accountLabel(LedgerAccount account) {
        return switch (account) { case CASH -> "Espèces"; case BANK -> "Banque"; case MOBILE_MONEY -> "Mobile money"; };
    }

    private static String typeLabel(EntryType type) {
        return switch (type) {
            case CONTRIBUTION -> "Cotisation"; case PENALTY -> "Pénalité"; case PAYOUT -> "Distribution";
            case EXPENSE -> "Dépense"; case LOAN -> "Prêt / financement"; case REFUND -> "Remboursement";
            case ADJUSTMENT -> "Ajustement"; case REVERSAL -> "Contrepassation";
        };
    }
}
