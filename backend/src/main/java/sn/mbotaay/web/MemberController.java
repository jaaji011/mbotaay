package sn.mbotaay.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Member;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.MemberService;
import sn.mbotaay.web.Dtos.ChangeMemberStatusRequest;
import sn.mbotaay.web.Dtos.CreateMemberRequest;
import sn.mbotaay.web.Dtos.ImportMembersRequest;
import sn.mbotaay.web.Dtos.ImportResult;
import sn.mbotaay.web.Dtos.MemberResponse;
import sn.mbotaay.web.Dtos.MemberStats;
import sn.mbotaay.web.Dtos.PagedResponse;

@RestController
@RequestMapping("/api/v1/members")
public class MemberController {

    private final MemberService service;

    public MemberController(MemberService service) {
        this.service = service;
    }

    /** Liste paginée. Sans filtre de statut, les membres archivés sont masqués. */
    @GetMapping
    @PreAuthorize("hasAuthority('MEMBER_READ')")
    public PagedResponse<MemberResponse> list(@RequestParam(required = false) MemberStatus status,
                                              @RequestParam(required = false) String category,
                                              @RequestParam(required = false) String sex,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size,
                                              @RequestParam(defaultValue = "lastName") String sort,
                                              @RequestParam(defaultValue = "asc") String dir) {
        Page<Member> result = service.search(status, category, sex, q, page, size, sort, dir);
        return new PagedResponse<>(result.map(MemberResponse::from).getContent(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('MEMBER_READ')")
    public MemberStats stats() {
        return service.stats();
    }

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('MEMBER_READ')")
    public List<String> categories() {
        return service.categories();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('MEMBER_READ')")
    public MemberResponse get(@PathVariable UUID id) {
        return MemberResponse.from(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEMBER_WRITE')")
    public MemberResponse create(@Valid @RequestBody CreateMemberRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return MemberResponse.from(service.create(req, actor));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('MEMBER_WRITE')")
    public MemberResponse update(@PathVariable UUID id, @Valid @RequestBody CreateMemberRequest req,
                                 @AuthenticationPrincipal AuthPrincipal actor) {
        return MemberResponse.from(service.update(id, req, actor));
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasAuthority('MEMBER_WRITE')")
    public MemberResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeMemberStatusRequest req,
                                       @AuthenticationPrincipal AuthPrincipal actor) {
        return MemberResponse.from(service.changeStatus(id, req.status(), req.reason(), actor));
    }

    /** Import en lot. Avec dryRun = true : simple vérification, rien n'est enregistré. */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('MEMBER_WRITE')")
    public ImportResult importMembers(@Valid @RequestBody ImportMembersRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.importRows(req.rows(), req.dryRun(), actor);
    }
}
