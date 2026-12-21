package io.github.akulebyakin.qopt.boot4.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Test entity with a to-one association that is EAGER by the JPA default. */
@Entity
@Table(name = "pets")
public class Pet {

    @Id
    Integer id;

    @ManyToOne
    Owner owner;
}
