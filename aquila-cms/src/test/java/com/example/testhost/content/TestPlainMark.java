package com.example.testhost.content;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Unmanaged; its inverse one-to-one with {@link TestPlain} is inherited from {@link TestPlainMarkBase} (DeleteIT). */
@Entity
@Table(name = "test_plain_mark")
public class TestPlainMark extends TestPlainMarkBase {
}
