package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
import sn.mbotaay.domain.Enums.LoanType;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.LoanService;
import sn.mbotaay.service.LoanService.LoanView;
import sn.mbotaay.service.LoanService.RepaymentView;

@RestController @RequestMapping("/api/v1/loans")
public class LoanController {
    public record CreateRequest(@NotNull LoanType loanType,@NotNull FundScope fundScope,@NotNull LedgerAccount accountType,UUID tontineId,UUID memberId,
                                @Size(min=2,max=160) String counterpartyName,@NotNull @Positive Long principalXof,
                                @NotNull @Size(min=2,max=500) String purpose,LocalDate dueDate) {}
    public record RepaymentRequest(@NotNull @Positive Long amountXof) {}
    public record ReasonRequest(@NotNull @Size(min=5,max=500) String reason) {}
    private final LoanService service;
    public LoanController(LoanService service){this.service=service;}

    @GetMapping @PreAuthorize("hasAnyAuthority('LOAN_MANAGE','LOAN_VALIDATE')")
    public List<LoanView> list(){return service.list();}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('LOAN_MANAGE')")
    public LoanView create(@Valid @RequestBody CreateRequest r,@AuthenticationPrincipal AuthPrincipal actor){
        return service.create(r.loanType(),r.fundScope(),r.accountType(),r.tontineId(),r.memberId(),r.counterpartyName(),r.principalXof(),r.purpose(),r.dueDate(),actor);
    }
    @PostMapping("/{id}/validate") @PreAuthorize("hasAuthority('LOAN_VALIDATE')")
    public LoanView validate(@PathVariable UUID id,@AuthenticationPrincipal AuthPrincipal actor){return service.validate(id,actor);}
    @PostMapping("/{id}/cancel") @PreAuthorize("hasAuthority('LOAN_VALIDATE')")
    public LoanView cancel(@PathVariable UUID id,@Valid @RequestBody ReasonRequest r,@AuthenticationPrincipal AuthPrincipal actor){return service.cancel(id,r.reason(),actor);}
    @PostMapping("/{id}/reverse") @PreAuthorize("hasAuthority('LOAN_VALIDATE')")
    public LoanView reverse(@PathVariable UUID id,@Valid @RequestBody ReasonRequest r,@AuthenticationPrincipal AuthPrincipal actor){return service.reverseLoan(id,r.reason(),actor);}
    @GetMapping("/{id}/repayments") @PreAuthorize("hasAnyAuthority('LOAN_MANAGE','LOAN_VALIDATE')")
    public List<RepaymentView> repayments(@PathVariable UUID id){return service.repayments(id);}
    @PostMapping("/{id}/repayments") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('LOAN_MANAGE')")
    public RepaymentView repayment(@PathVariable UUID id,@Valid @RequestBody RepaymentRequest r,@AuthenticationPrincipal AuthPrincipal actor){return service.requestRepayment(id,r.amountXof(),actor);}
    @PostMapping("/repayments/{repaymentId}/validate") @PreAuthorize("hasAuthority('LOAN_VALIDATE')")
    public RepaymentView validateRepayment(@PathVariable UUID repaymentId,@AuthenticationPrincipal AuthPrincipal actor){return service.validateRepayment(repaymentId,actor);}
    @PostMapping("/repayments/{repaymentId}/cancel") @PreAuthorize("hasAuthority('LOAN_VALIDATE')")
    public RepaymentView cancelRepayment(@PathVariable UUID repaymentId,@Valid @RequestBody ReasonRequest r,@AuthenticationPrincipal AuthPrincipal actor){return service.cancelRepayment(repaymentId,r.reason(),actor);}
    @PostMapping("/repayments/{repaymentId}/reverse") @PreAuthorize("hasAuthority('LOAN_VALIDATE')")
    public RepaymentView reverseRepayment(@PathVariable UUID repaymentId,@Valid @RequestBody ReasonRequest r,@AuthenticationPrincipal AuthPrincipal actor){return service.reverseRepayment(repaymentId,r.reason(),actor);}
}
