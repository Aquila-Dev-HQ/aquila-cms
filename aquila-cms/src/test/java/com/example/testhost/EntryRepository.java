package com.example.testhost;

import org.springframework.data.jpa.repository.JpaRepository;

/** Same simple name as the CMS's repository used to have; Spring Data would name the bean "entryRepository". */
public interface EntryRepository extends JpaRepository<Entry, Long> {}
