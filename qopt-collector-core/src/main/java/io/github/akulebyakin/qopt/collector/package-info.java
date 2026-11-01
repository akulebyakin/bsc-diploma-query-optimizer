/**
 * Framework-neutral collector used by both Spring Boot starters (ADR 0008). No Spring and no Jackson dependency.
 * Fail-open (NFR6): no exception thrown here may reach application code.
 */
package io.github.akulebyakin.qopt.collector;
