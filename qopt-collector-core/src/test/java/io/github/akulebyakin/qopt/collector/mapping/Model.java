package io.github.akulebyakin.qopt.collector.mapping;

import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

/** A small model shaped like Spring PetClinic, with one defect of each kind the mapping checks look for. */
final class Model {

    private Model() {
    }

    @Entity
    @Table(name = "owners")
    static class Owner {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        Integer id;

        @OneToMany(mappedBy = "owner", fetch = FetchType.EAGER)
        Set<Pet> pets = new HashSet<>();

        @OneToOne(mappedBy = "owner", fetch = FetchType.LAZY)
        Passport passport;
    }

    @Entity
    @Table(name = "passports")
    static class Passport {
        @Id
        Integer id;

        @OneToOne(fetch = FetchType.LAZY)
        Owner owner;
    }

    @Entity
    @Table(name = "pets")
    static class Pet {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        Integer id;

        @ManyToOne
        Owner owner;

        @ManyToOne(fetch = FetchType.LAZY)
        PetType type;

        @OneToMany(mappedBy = "pet")
        @BatchSize(size = 10)
        Set<Visit> visits = new HashSet<>();

        @ElementCollection
        @CollectionTable(name = "pet_tags")
        Set<String> tags = new HashSet<>();
    }

    @Entity
    @Table(name = "types")
    static class PetType {
        @Id
        Integer id;
    }

    @Entity
    @Table(name = "visits")
    static class Visit {
        @Id
        @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "visit_gen")
        @SequenceGenerator(name = "visit_gen", sequenceName = "visit_seq", allocationSize = 1)
        Integer id;

        @ManyToOne(fetch = FetchType.LAZY)
        Pet pet;
    }

    @Entity
    @Table(name = "vets")
    static class Vet {
        @Id
        @GeneratedValue(strategy = GenerationType.SEQUENCE)
        Integer id;

        @ManyToMany(fetch = FetchType.EAGER)
        @JoinTable(name = "vet_specialties")
        Set<Specialty> specialties = new HashSet<>();
    }

    @Entity
    @Table(name = "specialties")
    static class Specialty {
        @Id
        Integer id;
    }

    static final Class<?>[] ALL = {Owner.class, Pet.class, PetType.class, Visit.class, Vet.class, Specialty.class,
            Passport.class};
}
