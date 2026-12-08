package sn.mbotaay.service;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Organization;
import sn.mbotaay.repo.OrganizationRepository;

@Service
public class OrganizationBrandingService {
    public record Branding(String organizationName, String primaryColor) {}

    private final OrganizationRepository organizations;

    public OrganizationBrandingService(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    @Transactional(readOnly = true)
    public Branding get(UUID organizationId) {
        if (organizationId == null) return new Branding("Mbotaay", "#0f766e");
        Organization organization = organizations.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Association introuvable."));
        return new Branding(organization.getName(), organization.getPrimaryColor());
    }

    @Transactional
    public Branding updateColor(UUID organizationId, String color) {
        if (organizationId == null) throw new IllegalArgumentException("Aucune association liée à ce compte.");
        Organization organization = organizations.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Association introuvable."));
        organization.setPrimaryColor(color);
        return new Branding(organization.getName(), organization.getPrimaryColor());
    }
}
