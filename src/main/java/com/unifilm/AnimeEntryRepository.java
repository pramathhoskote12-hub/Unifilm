package com.unifilm;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AnimeEntryRepository extends JpaRepository<AnimeEntry, Long> {

    Optional<AnimeEntry> findByUserIdAndMalId(Long userId, Long malId);

    List<AnimeEntry> findByUserId(Long userId);
}
