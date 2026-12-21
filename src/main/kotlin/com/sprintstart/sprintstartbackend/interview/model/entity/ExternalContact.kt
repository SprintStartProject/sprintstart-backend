package com.sprintstart.sprintstartbackend.interview.model.entity

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * A company or person outside the team that a manager has entered on a project's team map.
 *
 * Entered by hand until something derives such contacts from the project's files.
 *
 * @property name The company or the contact's name as the map shows it.
 * @property person Who to talk to there, if known.
 * @property topic What the contact is about, for example "Reconciliation".
 * @property links The members who know this contact, each with how well.
 * @property createdBy The manager who entered the contact.
 */
@Entity
@Table(name = "external_contact")
class ExternalContact(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,
    @Column(name = "project_id", nullable = false)
    val projectId: UUID,
    @Column(nullable = false)
    var name: String,
    @Column
    var person: String? = null,
    @Column
    var topic: String? = null,
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "external_contact_link", joinColumns = [JoinColumn(name = "contact_id")])
    var links: MutableList<ContactLink> = mutableListOf(),
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
    @Column(name = "created_by", nullable = false)
    val createdBy: UUID,
)

/** One member knowing a contact; [strength] runs from 1 (acquainted) to 3 (the one to ask). */
@Embeddable
class ContactLink(
    @Column(name = "member_id", nullable = false)
    val memberId: UUID,
    @Column(nullable = false)
    val strength: Int,
)
