package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.ExpenseService;
import sn.mbotaay.service.ExpenseService.ExpenseView;

@RestController
@RequestMapping("/api/v1/expenses")
public class ExpenseController {
    public record CreateRequest(@NotNull FundScope fundScope,@NotNull LedgerAccount accountType, UUID tontineId,
                                @NotNull @Size(min=2,max=80) String category,
                                @NotNull @Size(min=2,max=500) String description,
                                @NotNull @Positive Long amountXof) {}
    public record ReasonRequest(@NotNull @Size(min=5,max=500) String reason) {}
    private final ExpenseService service;
    public ExpenseController(ExpenseService service) { this.service=service; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EXPENSE_MANAGE','EXPENSE_VALIDATE')")
    public List<ExpenseView> list() { return service.list(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EXPENSE_MANAGE')")
    public ExpenseView create(@Valid @RequestBody CreateRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.create(req.fundScope(),req.accountType(),req.tontineId(),req.category(),req.description(),req.amountXof(),actor);
    }

    @PostMapping("/{id}/validate")
    @PreAuthorize("hasAuthority('EXPENSE_VALIDATE')")
    public ExpenseView validate(@PathVariable UUID id,@AuthenticationPrincipal AuthPrincipal actor) { return service.validate(id,actor); }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('EXPENSE_VALIDATE')")
    public ExpenseView reject(@PathVariable UUID id,@Valid @RequestBody ReasonRequest req,@AuthenticationPrincipal AuthPrincipal actor) {
        return service.reject(id,req.reason(),actor);
    }

    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('EXPENSE_VALIDATE')")
    public ExpenseView reverse(@PathVariable UUID id,@Valid @RequestBody ReasonRequest req,@AuthenticationPrincipal AuthPrincipal actor) {
        return service.reverse(id,req.reason(),actor);
    }
}
