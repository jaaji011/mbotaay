package sn.mbotaay.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.ReportScheduleService;

@RestController
@RequestMapping("/api/v1/ledger/report-schedule")
@PreAuthorize("hasAuthority('LEDGER_READ')")
public class ReportScheduleController {
    private final ReportScheduleService service;
    public ReportScheduleController(ReportScheduleService service) { this.service=service; }
    @GetMapping public ReportScheduleService.ScheduleView get(@AuthenticationPrincipal AuthPrincipal actor) { return service.get(actor); }
    @PutMapping public ReportScheduleService.ScheduleView update(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestBody ReportScheduleService.UpdateRequest request) { return service.update(actor,request); }
}
