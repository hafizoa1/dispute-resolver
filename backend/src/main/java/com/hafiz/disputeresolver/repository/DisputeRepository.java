package com.hafiz.disputeresolver.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.hafiz.disputeresolver.model.Dispute;
import com.hafiz.disputeresolver.model.DisputeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DisputeRepository extends JpaRepository<Dispute, UUID> {

    List<Dispute> findAllByOrderByCreatedAtDesc();

    List<Dispute> findByStatusOrderByCreatedAtDesc(DisputeStatus status);

    // Row lock for check-then-write updates, so two concurrent saves can't both pass the
    // "is this still the text you started from?" check.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Dispute d where d.id = :id")
    Optional<Dispute> findByIdForUpdate(@Param("id") UUID id);

    Optional<Dispute> findByProviderDisputeReference(String providerDisputeReference);

    // Serialises every write that claims a provider case ID, so two notices with the same
    // ID arriving together can't both see "no case yet" and both create one. Released at
    // commit. The partial unique index on provider_dispute_reference is the backstop.
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtext(:reference))) locked", nativeQuery = true)
    Integer lockProviderDisputeReference(@Param("reference") String providerDisputeReference);
}
