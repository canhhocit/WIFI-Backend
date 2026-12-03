package com.wificaptive.portal.template.repository;
import java.util.UUID;

import com.wificaptive.portal.template.entity.PortalTemplateVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PortalTemplateVersionRepository extends JpaRepository<PortalTemplateVersion, UUID> {

    List<PortalTemplateVersion> findByTemplateIdOrderByVersionNumberDesc(UUID templateId);

    @Query("SELECT COALESCE(MAX(v.versionNumber), 0) FROM PortalTemplateVersion v WHERE v.templateId = :templateId")
    int findMaxVersionNumber(@Param("templateId") UUID templateId);

    Optional<PortalTemplateVersion> findByTemplateIdAndVersionNumber(UUID templateId, Integer versionNumber);

    @Query("SELECT DISTINCT v.templateId FROM PortalTemplateVersion v")
    List<UUID> findDistinctTemplateIds();

    @Modifying
    @Transactional
    @Query("DELETE FROM PortalTemplateVersion v WHERE v.id IN :ids")
    int deleteByIds(@Param("ids") Collection<UUID> ids);
}

