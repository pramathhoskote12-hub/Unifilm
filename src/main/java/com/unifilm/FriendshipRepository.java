package com.unifilm;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    Optional<Friendship> findByRequesterIdAndAddresseeId(Long requesterId, Long addresseeId);

    /** Requests waiting for this user to answer. */
    List<Friendship> findByAddresseeIdAndAcceptedFalseOrderByCreatedAtDesc(Long addresseeId);

    /** Requests this user sent that nobody has answered yet. */
    List<Friendship> findByRequesterIdAndAcceptedFalseOrderByCreatedAtDesc(Long requesterId);

    long countByAddresseeIdAndAcceptedFalse(Long addresseeId);

    @Query("select f from Friendship f where f.accepted = true and (f.requester.id = :userId or f.addressee.id = :userId)")
    List<Friendship> findAccepted(@Param("userId") Long userId);

    /** The row between two people, whichever of them sent it. */
    @Query("select f from Friendship f where (f.requester.id = :a and f.addressee.id = :b) or (f.requester.id = :b and f.addressee.id = :a)")
    List<Friendship> findBetween(@Param("a") Long a, @Param("b") Long b);
}
