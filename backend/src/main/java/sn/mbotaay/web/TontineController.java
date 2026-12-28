package sn.mbotaay.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.TontineService;
import sn.mbotaay.web.Dtos.AddParticipantRequest;
import sn.mbotaay.web.Dtos.AddParticipantsRequest;
import sn.mbotaay.web.Dtos.BalanceResponse;
import sn.mbotaay.web.Dtos.ChangeTontineStatusRequest;
import sn.mbotaay.web.Dtos.CreateTontineRequest;
import sn.mbotaay.web.Dtos.GenerateInstallmentsRequest;
import sn.mbotaay.web.Dtos.InstallmentResponse;
import sn.mbotaay.web.Dtos.TontineResponse;

@RestController
@RequestMapping("/api/v1/tontines")
public class TontineController {

    private final TontineService service;

    public TontineController(TontineService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TONTINE_READ')")
    public List<TontineResponse> list() {
        return service.list().stream().map(TontineResponse::from).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TONTINE_READ')")
    public TontineResponse get(@PathVariable UUID id) {
        return TontineResponse.from(service.view(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public TontineResponse create(@Valid @RequestBody CreateTontineRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return TontineResponse.from(service.create(req, actor));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public TontineResponse update(@PathVariable UUID id, @Valid @RequestBody CreateTontineRequest req,
                                  @AuthenticationPrincipal AuthPrincipal actor) {
        return TontineResponse.from(service.update(id, req, actor));
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public TontineResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeTontineStatusRequest req,
                                        @AuthenticationPrincipal AuthPrincipal actor) {
        return TontineResponse.from(service.changeStatus(id, req.status(), req.reason(), actor));
    }

    /** Supprime un brouillon sans aucune donnée financière (sinon : clôturer). */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        service.delete(id, actor);
    }

    @PostMapping("/{id}/participants")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public void addParticipant(@PathVariable UUID id, @Valid @RequestBody AddParticipantRequest req) {
        service.addParticipant(id, req.memberId(), req.rotationOrder());
    }

    @PostMapping("/{id}/participants/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public void addParticipants(@PathVariable UUID id, @Valid @RequestBody AddParticipantsRequest req) {
        service.addParticipants(id, req.memberIds());
    }

    @PostMapping("/{id}/installments/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public List<InstallmentResponse> generate(@PathVariable UUID id, @Valid @RequestBody GenerateInstallmentsRequest req,
                                               @AuthenticationPrincipal AuthPrincipal actor) {
        return service.generateInstallments(id, req.cycles(),actor).stream().map(InstallmentResponse::from).toList();
    }

    @GetMapping("/{id}/installments")
    @PreAuthorize("hasAuthority('TONTINE_READ')")
    public List<InstallmentResponse> installments(@PathVariable UUID id) {
        return service.installments(id).stream().map(InstallmentResponse::from).toList();
    }

    @GetMapping("/{id}/balance")
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    public BalanceResponse balance(@PathVariable UUID id) {
        return service.balance(id);
    }
}
