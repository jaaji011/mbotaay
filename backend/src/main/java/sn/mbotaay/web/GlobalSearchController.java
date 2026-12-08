package sn.mbotaay.web;

import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.GlobalSearchService;
import sn.mbotaay.web.Dtos.SearchResult;

@RestController
@RequestMapping("/api/v1/search")
public class GlobalSearchController {
    private final GlobalSearchService service;

    public GlobalSearchController(GlobalSearchService service) {
        this.service = service;
    }

    @GetMapping
    public List<SearchResult> search(@RequestParam @Size(max = 200) String q,
                                     @AuthenticationPrincipal AuthPrincipal actor) {
        return service.search(q, actor);
    }
}
