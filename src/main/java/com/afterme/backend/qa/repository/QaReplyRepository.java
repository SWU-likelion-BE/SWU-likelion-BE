package com.afterme.backend.qa.repository;

import com.afterme.backend.qa.domain.QaReply;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface QaReplyRepository extends JpaRepository<QaReply, Long> {
    List<QaReply> findByThread_IdOrderByIdAsc(Long threadId);
    Optional<QaReply> findByIdAndThread_Id(Long id, Long threadId);
}
