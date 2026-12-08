package sn.mbotaay.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.service.LedgerService;

@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Dakar");
    private final LedgerService service;
    public LedgerController(LedgerService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    public LedgerService.JournalResponse journal(@RequestParam(required=false) LedgerAccount account,
            @RequestParam(required=false) FundScope scope, @RequestParam(required=false) UUID tontineId,
            @RequestParam(required=false) EntryType type,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        Instant fromAt=from==null?null:from.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant toAt=to==null?null:to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        return service.journal(account,scope,tontineId,type,fromAt,toAt,page,size);
    }

    @GetMapping(value = "/export.csv", produces = "text/csv;charset=UTF-8")
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    public ResponseEntity<byte[]> exportCsv(@RequestParam(required=false) LedgerAccount account,
            @RequestParam(required=false) FundScope scope, @RequestParam(required=false) UUID tontineId,
            @RequestParam(required=false) EntryType type,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        Instant fromAt=from==null?null:from.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant toAt=to==null?null:to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        byte[] csv = service.exportCsv(account,scope,tontineId,type,fromAt,toAt);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=journal-financier.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).contentLength(csv.length).body(csv);
    }

    @GetMapping(value = "/export.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    public ResponseEntity<byte[]> exportPdf(@RequestParam(required=false) LedgerAccount account,
            @RequestParam(required=false) FundScope scope, @RequestParam(required=false) UUID tontineId,
            @RequestParam(required=false) EntryType type,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        Instant fromAt=from==null?null:from.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant toAt=to==null?null:to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        byte[] pdf = service.exportPdf(account,scope,tontineId,type,fromAt,toAt);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=rapport-grand-livre.pdf")
                .contentType(MediaType.APPLICATION_PDF).contentLength(pdf.length).body(pdf);
    }

    @GetMapping(value = "/export.xlsx", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    public ResponseEntity<byte[]> exportExcel(@RequestParam(required=false) LedgerAccount account,
            @RequestParam(required=false) FundScope scope, @RequestParam(required=false) UUID tontineId,
            @RequestParam(required=false) EntryType type,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        Instant fromAt=from==null?null:from.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant toAt=to==null?null:to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        byte[] xlsx = service.exportExcel(account,scope,tontineId,type,fromAt,toAt);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=journal-financier.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(xlsx.length).body(xlsx);
    }
}
