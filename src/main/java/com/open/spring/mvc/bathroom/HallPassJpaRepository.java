package com.open.spring.mvc.bathroom;

import java.util.List;
import java.util.Optional;

import org.springframework.data.repository.CrudRepository;

public interface HallPassJpaRepository extends CrudRepository<HallPass, Long> {
    // A person should have one open pass, but older data can hold several, so never expect exactly one
    Optional<HallPass> findFirstByPersonIdAndCheckoutIsNullOrderByIdAsc(String student_email);
    List<HallPass> findAllByPersonIdAndCheckoutIsNull(String student_email);
}
