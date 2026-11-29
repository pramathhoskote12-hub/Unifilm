package com.unifilm;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MonthlyVoteRepository extends JpaRepository<MonthlyVote, Long> {

    Optional<MonthlyVote> findByUserIdAndMonth(Long userId, String month);

    List<MonthlyVote> findByMonth(String month);

}
