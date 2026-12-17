package com.mistakemap.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MisconceptionCatalogRepository
        extends JpaRepository<MisconceptionCatalog, String> {
}
