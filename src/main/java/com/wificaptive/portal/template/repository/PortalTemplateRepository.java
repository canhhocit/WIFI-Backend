package com.wificaptive.portal.template.repository;
import java.util.UUID;

import com.wificaptive.portal.template.entity.PortalTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PortalTemplateRepository extends JpaRepository<PortalTemplate, UUID> {
    List<PortalTemplate> findByActiveTrue();
}

