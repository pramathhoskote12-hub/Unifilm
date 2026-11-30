package com.unifilm;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MovieCommentRepository extends JpaRepository<MovieComment, Long> {

    List<MovieComment> findByMovieId(Long movieId);

    long countByUserIdAndCreatedAtAfter(Long userId, java.time.LocalDateTime after);

}
