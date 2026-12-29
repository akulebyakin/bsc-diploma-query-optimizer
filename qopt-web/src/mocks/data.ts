/**
 * Demo data of the mock server: Spring PetClinic (the MVP target application, bench/petclinic). Names, numbers and
 * texts follow the examples of the UX specification; they are example values, not measurements.
 */
import type {
  Measurement,
  PlanPair,
  QueryChange,
  ProblemDetail,
  ProjectSummary,
  Role,
  Snapshot,
  StatusChange,
  Suggestion,
  Verification,
  VerificationResult,
} from '@/shared/api/types';
import { logNormal, seeded } from './random';

/** Public demo value of the mock server only. The real platform has no default passwords (docs/database/security.md). */
export const DEMO_PASSWORD = 'demo';

export interface MockUser {
  id: number;
  fullName: string;
  displayName: string;
  email: string;
  roles: Role[];
  active: boolean;
  lastSignInAt: string | null;
}

const now = Date.now();
export const ago = (minutes: number): string => new Date(now - minutes * 60_000).toISOString();

export function initialUsers(): MockUser[] {
  return [
    {
      id: 1,
      fullName: 'Dana Kowalski',
      displayName: 'D. K.',
      email: 'developer@example.org',
      roles: ['DEVELOPER'],
      active: true,
      lastSignInAt: ago(90),
    },
    {
      id: 2,
      fullName: 'Alex Petrov',
      displayName: 'A. P.',
      email: 'tech.lead@example.org',
      roles: ['TECH_LEAD', 'DEVELOPER'],
      active: true,
      lastSignInAt: ago(40),
    },
    {
      id: 3,
      fullName: 'Dmitri Bauer',
      displayName: 'D. B.',
      email: 'dba@example.org',
      roles: ['DBA'],
      active: true,
      lastSignInAt: ago(60 * 26),
    },
    {
      id: 4,
      fullName: 'Ada Morgan',
      displayName: 'A. M.',
      email: 'admin@example.org',
      roles: ['ADMINISTRATOR'],
      active: true,
      lastSignInAt: ago(15),
    },
    {
      id: 5,
      fullName: 'Ivan Novak',
      displayName: 'I. N.',
      email: 'former@example.org',
      roles: ['DEVELOPER'],
      active: false,
      lastSignInAt: ago(60 * 24 * 40),
    },
  ];
}

export type MockProject = Omit<ProjectSummary, 'connection' | 'lastDataAt' | 'canManage'> & {
  /** Who registered it (ADR 0073). */
  ownerId: number;
  members: { userId: number; addedAt: string }[];
  tokenHint: string;
  tokenCreatedAt: string;
  firstQueryAt: string | null;
  endpoints: number;
  queries: number;
  /** The demo application keeps sending: last contact and last data are "now" on every read (ADR 0060). */
  streaming: boolean;
  lastSeenAt: string | null;
  lastDataAt: string | null;
  lastRejectedAt: string | null;
  rejectedRequests: number;
  replacedKeyHint: string | null;
};

/** The demo developer, tech lead and DBA work in every demo project of the administrator. */
const team = () => [1, 2, 3].map((userId) => ({ userId, addedAt: ago(20) }));

export function initialProjects(): MockProject[] {
  return [
    {
      id: 1,
      name: 'Spring PetClinic',
      ownerId: 4,
      members: team(),
      queriesLast24h: 1840,
      openProblems: 7,
      registeredAt: ago(60 * 24 * 26),
      hasSnapshot: true,
      tokenHint: '3f9a',
      tokenCreatedAt: ago(60 * 24 * 26),
      firstQueryAt: ago(60 * 24 * 26 - 2),
      endpoints: 6,
      queries: 1_214_300,
      streaming: true,
      lastSeenAt: null,
      lastDataAt: null,
      lastRejectedAt: null,
      rejectedRequests: 0,
      replacedKeyHint: null,
    },
    {
      id: 2,
      name: 'Visits Service',
      ownerId: 4,
      members: team(),
      queriesLast24h: 620,
      openProblems: 1,
      registeredAt: ago(60 * 24 * 9),
      hasSnapshot: false,
      tokenHint: 'b71c',
      tokenCreatedAt: ago(60 * 24 * 9),
      firstQueryAt: ago(60 * 24 * 9 - 5),
      endpoints: 3,
      queries: 620,
      // stopped three hours ago: the demo shows "Not connected"
      streaming: false,
      lastSeenAt: ago(180),
      lastDataAt: ago(185),
      lastRejectedAt: null,
      rejectedRequests: 0,
      replacedKeyHint: null,
    },
    {
      id: 3,
      name: 'Billing API',
      ownerId: 4,
      members: team(),
      queriesLast24h: 0,
      openProblems: 0,
      registeredAt: ago(30),
      hasSnapshot: false,
      tokenHint: '9d02',
      tokenCreatedAt: ago(30),
      firstQueryAt: null,
      endpoints: 0,
      queries: 0,
      streaming: false,
      lastSeenAt: null,
      lastDataAt: null,
      lastRejectedAt: null,
      rejectedRequests: 0,
      replacedKeyHint: null,
    },
  ];
}

export const endpointsByProject: Record<number, string[]> = {
  1: [
    'GET /owners',
    'GET /owners/{ownerId}',
    'GET /vets.html',
    'POST /owners/{ownerId}/edit',
    'GET /owners/{ownerId}/pets/new',
    'GET /oups',
  ],
  2: ['GET /visits', 'GET /visits/{visitId}', 'POST /visits'],
  3: [],
};

export function initialSnapshots(): Record<number, Snapshot[]> {
  return {
    1: [
      {
        id: 1,
        fileName: 'petclinic-copy.dump',
        serverVersion: '18.0',
        sizeBytes: 858_993_459,
        registeredAt: ago(60 * 24 * 26),
        registeredBy: 'D. B.',
        uploaded: false,
      },
    ],
    2: [],
    3: [],
  };
}

/** Positions 4-6, 8-10, 12-13, 15-17, 19-21 of 21 queries are the repeated query (SCR-06 example). */
const visitsSequence = Array.from({ length: 21 }, (_, i) =>
  [3, 4, 5, 7, 8, 9, 11, 12, 14, 15, 16, 18, 19, 20].includes(i),
);

const ownersPlan = `Seq Scan on owners  (cost=0.00..2137.00 rows=120 width=58)
  Filter: ((last_name)::text ~~ 'Dav%'::text)`;

type MockProblem = Omit<
  ProblemDetail,
  'fixTitle' | 'suggestions' | 'facts' | 'activity' | 'leadProblemId' | 'sameQuery' | 'topQueries'
> & {
  projectId: number;
  facts?: ProblemDetail['facts'];
  /** Queries of a chatty request; the finding and the suggestion are looked up by id (ADR 0081). */
  topQueries?: { perRequest: number; query: string; problemId?: number; suggestionId?: number }[];
};

export function initialProblems(): MockProblem[] {
  return [
    {
      id: 108,
      projectId: 1,
      type: 'CHATTY_REQUEST',
      status: 'OPEN',
      title: 'Too many queries per request',
      summary: '21 queries per request',
      endpoint: 'GET /owners',
      measure: { value: 21, unit: 'QUERIES' },
      placeInCode: 'OwnerController.processFindForm()',
      calls: 38640,
      shareOfTime: 1,
      totalDurationMs: 42142,
      lastDetectedAt: ago(12),
      query: 'select v.id, v.visit_date, v.description\nfrom visits v where v.pet_id = ?',
      isReadQuery: true,
      callPath: ['OwnerController.processFindForm()', 'OwnerRepository.findByLastNameStartingWith()'],
      facts: [
        { name: 'statements_median', label: 'Statements per request (median)', value: '21', unit: null },
        { name: 'statements_max', label: 'Statements per request (max)', value: '27', unit: null },
        { name: 'requests', label: 'Requests', value: '1840', unit: null },
        { name: 'distinct_statements', label: 'Different statements', value: '5', unit: null },
        { name: 'threshold', label: 'Threshold (median)', value: '20', unit: null },
      ],
      topQueries: [
        {
          perRequest: 14,
          query: 'select v.id, v.visit_date, v.description\nfrom visits v where v.pet_id = ?',
          problemId: 101,
          suggestionId: 201,
        },
        { perRequest: 4, query: 'select t.id, t.name from types t where t.id = ?' },
        {
          perRequest: 1,
          query:
            'select o.id, o.first_name, o.last_name, o.address, o.city, o.telephone from owners o where o.last_name like ?',
          problemId: 102,
          suggestionId: 203,
        },
      ],
      noSuggestionReason: null,
    },
    {
      id: 101,
      projectId: 1,
      type: 'N_PLUS_ONE',
      status: 'OPEN',
      title: 'Same query repeated: visits',
      summary: '14 repeated queries per request',
      endpoint: 'GET /owners',
      measure: { value: 14, unit: 'TIMES' },
      placeInCode: 'OwnerController.processFindForm()',
      calls: 25760,
      shareOfTime: 0.62,
      totalDurationMs: 26128,
      lastDetectedAt: ago(12),
      query: 'select v.id, v.visit_date, v.description\nfrom visits v where v.pet_id = ?',
      isReadQuery: true,
      callPath: [
        'OwnerController.processFindForm()',
        'OwnerRepository.findByLastNameStartingWith()',
        'Pet.visits @OneToMany(fetch = EAGER)',
      ],
      nPlusOne: {
        repeated: 14,
        queriesInRequest: 21,
        threshold: 10,
        affectedRequests: 1840,
        sequence: visitsSequence,
      },
      noSuggestionReason: null,
    },
    {
      id: 102,
      projectId: 1,
      type: 'FULL_SCAN',
      status: 'OPEN',
      title: 'Search without an index: owners',
      summary: 'Sequential scan of about 100,000 rows',
      endpoint: 'GET /owners',
      measure: { value: 100000, unit: 'ROWS' },
      placeInCode: 'OwnerRepository.findByLastNameStartingWith()',
      calls: 1840,
      shareOfTime: 0.31,
      totalDurationMs: 13064,
      lastDetectedAt: ago(12),
      query:
        'select o.id, o.first_name, o.last_name, o.address, o.city, o.telephone from owners o where o.last_name like ?',
      isReadQuery: true,
      callPath: ['OwnerController.processFindForm()', 'OwnerRepository.findByLastNameStartingWith()'],
      fullScan: {
        table: 'public.owners',
        tableRows: 100000,
        planRows: 120,
        filter: "(last_name ~~ 'Dav%'::text)",
        plan: ownersPlan,
      },
      noSuggestionReason: null,
    },
    {
      id: 103,
      projectId: 1,
      type: 'N_PLUS_ONE',
      status: 'OPEN',
      title: 'Same query repeated: pets',
      summary: '11 repeated queries per request',
      endpoint: 'GET /owners/{ownerId}',
      measure: { value: 11, unit: 'TIMES' },
      placeInCode: 'OwnerController.showOwner()',
      calls: 8360,
      shareOfTime: 0.22,
      totalDurationMs: 4100,
      lastDetectedAt: ago(12),
      query: 'select p.id, p.name, p.birth_date, p.type_id from pets p where p.owner_id = ?',
      isReadQuery: true,
      callPath: ['OwnerController.showOwner()', 'Owner.pets @OneToMany(fetch = EAGER)'],
      nPlusOne: {
        repeated: 11,
        queriesInRequest: 14,
        threshold: 10,
        affectedRequests: 760,
        sequence: Array.from({ length: 14 }, (_, i) => i > 1 && i < 13),
      },
      noSuggestionReason: null,
    },
    {
      id: 104,
      projectId: 1,
      type: 'N_PLUS_ONE',
      status: 'OPEN',
      title: 'Same query repeated: specialties',
      summary: '12 repeated queries per request',
      endpoint: 'GET /vets.html',
      measure: { value: 12, unit: 'TIMES' },
      placeInCode: 'VetController.showVetList()',
      calls: 5040,
      shareOfTime: 0.48,
      totalDurationMs: 3900,
      lastDetectedAt: ago(60 * 30),
      query:
        'select s.id, s.name from specialties s join vet_specialties vs on vs.specialty_id = s.id where vs.vet_id = ?',
      isReadQuery: true,
      callPath: ['VetController.showVetList()', 'Vet.specialties @ManyToMany(fetch = EAGER)'],
      nPlusOne: {
        repeated: 12,
        queriesInRequest: 13,
        threshold: 10,
        affectedRequests: 420,
        sequence: Array.from({ length: 13 }, (_, i) => i > 0),
      },
      noSuggestionReason: null,
    },
    {
      id: 105,
      projectId: 1,
      type: 'FULL_SCAN',
      status: 'OPEN',
      title: 'Search without an index: visits',
      summary: 'Sequential scan of about 400,000 rows',
      endpoint: 'GET /owners/{ownerId}',
      measure: { value: 400000, unit: 'ROWS' },
      placeInCode: 'VisitRepository.findByPetId()',
      calls: 760,
      shareOfTime: 0.18,
      totalDurationMs: 2800,
      lastDetectedAt: ago(12),
      query: 'select v.id, v.visit_date, v.description from visits v where v.pet_id = ?',
      isReadQuery: true,
      callPath: ['OwnerController.showOwner()', 'VisitRepository.findByPetId()'],
      fullScan: {
        table: 'public.visits',
        tableRows: 400000,
        planRows: 4,
        filter: '(pet_id = $1)',
        plan: 'Seq Scan on visits  (cost=0.00..7834.00 rows=4 width=40)\n  Filter: (pet_id = $1)',
      },
      noSuggestionReason: null,
    },
    {
      id: 106,
      projectId: 1,
      type: 'N_PLUS_ONE',
      status: 'OPEN',
      title: 'Same update repeated: pets',
      summary: '10 repeated statements per request',
      endpoint: 'POST /owners/{ownerId}/edit',
      measure: { value: 10, unit: 'TIMES' },
      placeInCode: 'OwnerController.processUpdateOwnerForm()',
      calls: 350,
      shareOfTime: 0.12,
      totalDurationMs: 310,
      lastDetectedAt: ago(60 * 5),
      query: 'update pets set name = ?, birth_date = ?, type_id = ?, owner_id = ? where id = ?',
      isReadQuery: false,
      callPath: [
        'OwnerController.processUpdateOwnerForm()',
        'OwnerRepository.save()',
        'Owner.pets @OneToMany(cascade = ALL)',
      ],
      nPlusOne: {
        repeated: 10,
        queriesInRequest: 12,
        threshold: 10,
        affectedRequests: 35,
        sequence: Array.from({ length: 12 }, (_, i) => i > 1),
      },
      noSuggestionReason: null,
    },
    {
      id: 107,
      projectId: 1,
      type: 'FULL_SCAN',
      status: 'NOT_DETECTED',
      title: 'Search without an index: types',
      summary: 'Not found in the latest analysis',
      endpoint: 'GET /owners/{ownerId}/pets/new',
      measure: { value: 6, unit: 'ROWS' },
      placeInCode: 'PetTypeRepository.findPetTypes()',
      calls: 12,
      shareOfTime: 0.04,
      totalDurationMs: 20,
      lastDetectedAt: ago(60 * 24 * 12),
      query: 'select t.id, t.name from types t order by t.name',
      isReadQuery: true,
      callPath: ['PetController.populatePetTypes()', 'PetTypeRepository.findPetTypes()'],
      fullScan: {
        table: 'public.types',
        tableRows: 6,
        planRows: 6,
        filter: null,
        plan: 'Seq Scan on types  (cost=0.00..1.06 rows=6 width=36)',
      },
      noSuggestionReason: 'the table has only 6 rows, so an index would not be used',
    },
    {
      id: 109,
      projectId: 1,
      type: 'UNBOUNDED_RESULT',
      status: 'WONT_FIX',
      wontFix: {
        reason: 'The clinic has 6 vets, so the whole list stays small.',
        markedAt: ago(60 * 24 * 3),
        markedBy: 'T. L.',
      },
      title: 'Query without a row limit: vets',
      summary: 'Returns every row of the table',
      endpoint: 'GET /vets.html',
      measure: { value: 6, unit: 'ROWS' },
      placeInCode: 'VetRepository.findAll()',
      calls: 310,
      shareOfTime: 0.05,
      totalDurationMs: 140,
      lastDetectedAt: ago(12),
      query: 'select v.id, v.first_name, v.last_name from vets v',
      isReadQuery: true,
      callPath: ['VetController.showVetList()', 'VetRepository.findAll()'],
      facts: [
        { name: 'advice', label: 'Advice', value: 'Load one page of rows at a time.', unit: null },
        { name: 'no_suggestion_reason', label: 'No suggestion', value: 'advice only', unit: null },
      ],
      noSuggestionReason: 'advice only',
    },
    {
      id: 201,
      projectId: 2,
      type: 'N_PLUS_ONE',
      status: 'OPEN',
      title: 'Same query repeated: pets',
      summary: '11 repeated queries per request',
      endpoint: 'GET /visits',
      measure: { value: 11, unit: 'TIMES' },
      placeInCode: 'VisitController.listVisits()',
      calls: 6820,
      shareOfTime: 0.55,
      totalDurationMs: 2100,
      lastDetectedAt: ago(30),
      query: 'select p.id, p.name from pets p where p.id = ?',
      isReadQuery: true,
      callPath: ['VisitController.listVisits()', 'Visit.pet @ManyToOne(fetch = EAGER)'],
      nPlusOne: {
        repeated: 11,
        queriesInRequest: 12,
        threshold: 10,
        affectedRequests: 620,
        sequence: Array.from({ length: 12 }, (_, i) => i > 0),
      },
      noSuggestionReason: null,
    },
  ];
}

type MockSuggestion = Omit<
  Suggestion,
  | 'problemTitle'
  | 'runningVerificationId'
  | 'lastVerificationId'
  | 'verdict'
  | 'speedup'
  | 'lastTestedAt'
  | 'problemIds'
  | 'mergedIntoId'
> & {
  projectId: number;
  /** Further problems the suggestion addresses besides problemId (ADR 0034). */
  linkedProblemIds?: number[];
  mergedIntoId?: number | null;
};

const batchDiff = `--- a/src/main/java/org/springframework/samples/petclinic/owner/Pet.java
+++ b/src/main/java/org/springframework/samples/petclinic/owner/Pet.java
@@ -57,6 +57,7 @@ public class Pet extends NamedEntity {
 	@OneToMany(cascade = CascadeType.ALL, fetch = FetchType.EAGER)
 	@JoinColumn(name = "pet_id")
 	@OrderBy("date ASC")
+	@BatchSize(size = 20)
 	private final Set<Visit> visits = new LinkedHashSet<>();`;

const history = (...rows: StatusChange[]) => rows;

export function initialSuggestions(): MockSuggestion[] {
  return [
    {
      id: 201,
      projectId: 1,
      problemId: 101,
      kind: 'N_PLUS_ONE_FIX',
      status: 'VERIFIED',
      title: 'Load visits in batches',
      change: '@BatchSize(size = 20) on Pet.visits',
      diff: batchDiff,
      expectedEffect: '21 -> 8 queries per request (estimate, not a measurement)',
      changesData: false,
      history: history(
        {
          oldStatus: null,
          newStatus: 'UNVERIFIED',
          changedAt: ago(60 * 24 * 2),
          changedBy: null,
          reason: null,
        },
        {
          oldStatus: 'UNVERIFIED',
          newStatus: 'VERIFIED',
          changedAt: ago(60 * 3),
          changedBy: 'D. K.',
          reason: null,
        },
      ),
    },
    {
      id: 202,
      projectId: 1,
      problemId: 101,
      kind: 'QUERY_REWRITE',
      status: 'UNVERIFIED',
      title: 'Fetch visits with a join',
      change: 'left join fetch o.pets p left join fetch p.visits',
      diff: `-select o from Owner o where o.lastName like :lastName\n+select distinct o from Owner o left join fetch o.pets p left join fetch p.visits where o.lastName like :lastName`,
      expectedEffect: '21 -> 1 query per request (estimate, not a measurement)',
      changesData: false,
      history: history({
        oldStatus: null,
        newStatus: 'UNVERIFIED',
        changedAt: ago(60 * 24 * 2),
        changedBy: null,
        reason: null,
      }),
    },
    {
      id: 203,
      projectId: 1,
      problemId: 102,
      kind: 'CREATE_INDEX',
      status: 'VERIFIED',
      title: 'Add an index on owners.last_name',
      change: 'CREATE INDEX owners_last_name_idx ON owners (last_name text_pattern_ops)',
      diff: '+CREATE INDEX owners_last_name_idx ON owners (last_name text_pattern_ops);',
      expectedEffect: null,
      changesData: false,
      history: history(
        {
          oldStatus: null,
          newStatus: 'UNVERIFIED',
          changedAt: ago(60 * 24 * 2),
          changedBy: null,
          reason: null,
        },
        {
          oldStatus: 'UNVERIFIED',
          newStatus: 'VERIFIED',
          changedAt: ago(60 * 20),
          changedBy: 'D. B.',
          reason: null,
        },
      ),
    },
    {
      id: 204,
      projectId: 1,
      problemId: 104,
      kind: 'N_PLUS_ONE_FIX',
      status: 'ACCEPTED',
      title: 'Load specialties with the vets',
      change: '@BatchSize(size = 16) on Vet.specialties',
      diff: '+\t@BatchSize(size = 16)\n \tprivate Set<Specialty> specialties;',
      expectedEffect: '13 -> 2 queries per request (estimate, not a measurement)',
      changesData: false,
      history: history(
        {
          oldStatus: null,
          newStatus: 'UNVERIFIED',
          changedAt: ago(60 * 24 * 6),
          changedBy: null,
          reason: null,
        },
        {
          oldStatus: 'UNVERIFIED',
          newStatus: 'VERIFIED',
          changedAt: ago(60 * 24 * 5),
          changedBy: 'D. K.',
          reason: null,
        },
        {
          oldStatus: 'VERIFIED',
          newStatus: 'ACCEPTED',
          changedAt: ago(60 * 24 * 4),
          changedBy: 'A. P.',
          reason: 'Clear gain on the vets page; apply with the next release.',
        },
      ),
    },
    {
      id: 205,
      projectId: 1,
      problemId: 103,
      kind: 'N_PLUS_ONE_FIX',
      status: 'VERIFIED',
      title: 'Load pets in batches',
      change: '@BatchSize(size = 10) on Owner.pets',
      diff: '+\t@BatchSize(size = 10)\n \tprivate final List<Pet> pets = new ArrayList<>();',
      expectedEffect: null,
      changesData: false,
      history: history(
        {
          oldStatus: null,
          newStatus: 'UNVERIFIED',
          changedAt: ago(60 * 24 * 6),
          changedBy: null,
          reason: null,
        },
        {
          oldStatus: 'UNVERIFIED',
          newStatus: 'VERIFIED',
          changedAt: ago(60 * 24 * 3),
          changedBy: 'D. K.',
          reason: null,
        },
        {
          oldStatus: 'VERIFIED',
          newStatus: 'REJECTED',
          changedAt: ago(60 * 24 * 3 - 30),
          changedBy: 'A. P.',
          reason: 'No measurable effect: owners have 1-2 pets in production.',
        },
      ),
    },
    {
      id: 206,
      projectId: 1,
      problemId: 105,
      kind: 'CREATE_INDEX',
      status: 'UNVERIFIED',
      title: 'Add an index on visits.pet_id',
      change: 'CREATE INDEX visits_pet_id_idx ON visits (pet_id)',
      diff: '+CREATE INDEX visits_pet_id_idx ON visits (pet_id);',
      expectedEffect: null,
      changesData: false,
      history: history({
        oldStatus: null,
        newStatus: 'UNVERIFIED',
        changedAt: ago(60 * 24),
        changedBy: null,
        reason: null,
      }),
    },
    {
      id: 207,
      projectId: 1,
      problemId: 106,
      kind: 'N_PLUS_ONE_FIX',
      status: 'UNVERIFIED',
      title: 'Update pets in one batch',
      change: 'hibernate.jdbc.batch_size=20',
      diff: '+spring.jpa.properties.hibernate.jdbc.batch_size=20',
      expectedEffect: null,
      changesData: true,
      history: history({
        oldStatus: null,
        newStatus: 'UNVERIFIED',
        changedAt: ago(60 * 5),
        changedBy: null,
        reason: null,
      }),
    },
    {
      id: 208,
      projectId: 2,
      problemId: 201,
      kind: 'N_PLUS_ONE_FIX',
      status: 'UNVERIFIED',
      title: 'Load pets with the visits',
      change: 'join fetch v.pet',
      diff: '+select v from Visit v join fetch v.pet',
      expectedEffect: null,
      changesData: false,
      history: history({
        oldStatus: null,
        newStatus: 'UNVERIFIED',
        changedAt: ago(60),
        changedBy: null,
        reason: null,
      }),
    },
  ];
}

export type MockVerification = Verification & {
  projectId: number;
  snapshotId: number;
  workload: string;
  startedPollAt?: number;
};

export function initialVerifications(): MockVerification[] {
  const base = {
    projectId: 1,
    snapshotId: 1,
    queuePosition: null,
    step: null,
    run: null,
    secondsLeft: null,
    failureReason: null,
  };
  return [
    {
      ...base,
      id: 301,
      suggestionId: 201,
      suggestionTitle: 'Load visits in batches',
      problemId: 101,
      status: 'DONE',
      requestedAt: ago(60 * 3 + 6),
      startedAt: ago(60 * 3 + 5),
      finishedAt: ago(60 * 3),
      requestedBy: 'D. K.',
      repetitions: 10,
      verdict: 'IMPROVES',
      workload: 'Recorded executions of the query, last 24 hours',
    },
    {
      ...base,
      id: 302,
      suggestionId: 203,
      suggestionTitle: 'Add an index on owners.last_name',
      problemId: 102,
      status: 'DONE',
      requestedAt: ago(60 * 20 + 5),
      startedAt: ago(60 * 20 + 4),
      finishedAt: ago(60 * 20),
      requestedBy: 'D. B.',
      repetitions: 10,
      verdict: 'INCONCLUSIVE',
      workload: 'Recorded executions of the query, last 24 hours',
    },
    {
      ...base,
      id: 303,
      suggestionId: 204,
      suggestionTitle: 'Load specialties with the vets',
      problemId: 104,
      status: 'DONE',
      requestedAt: ago(60 * 24 * 5 + 7),
      startedAt: ago(60 * 24 * 5 + 6),
      finishedAt: ago(60 * 24 * 5),
      requestedBy: 'D. K.',
      repetitions: 20,
      verdict: 'IMPROVES',
      workload: 'Recorded executions of the query, last 7 days',
    },
    {
      ...base,
      id: 304,
      suggestionId: 205,
      suggestionTitle: 'Load pets in batches',
      problemId: 103,
      status: 'DONE',
      requestedAt: ago(60 * 24 * 3 + 6),
      startedAt: ago(60 * 24 * 3 + 5),
      finishedAt: ago(60 * 24 * 3),
      requestedBy: 'D. K.',
      repetitions: 10,
      verdict: 'NEUTRAL',
      workload: 'Recorded executions of the query, last 24 hours',
    },
    {
      ...base,
      id: 305,
      suggestionId: 202,
      suggestionTitle: 'Fetch visits with a join',
      problemId: 101,
      status: 'FAILED',
      requestedAt: ago(60 * 26),
      startedAt: ago(60 * 26 - 1),
      finishedAt: ago(60 * 26 - 2),
      requestedBy: 'D. K.',
      repetitions: 10,
      verdict: null,
      workload: 'Recorded executions of the query, last 24 hours',
      failureReason:
        'the database copy could not be started because the platform has less than 2,048 MB of free memory',
    },
  ];
}

/** `EXPLAIN (FORMAT JSON)` text as the replay records it and the API sends it (ADR 0043). */
const explain = (plan: object) => JSON.stringify([{ Plan: plan }], null, 2);

function node(
  type: string,
  cost: [number, number],
  rows: number,
  extra: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    'Node Type': type,
    'Parallel Aware': false,
    'Async Capable': false,
    ...extra,
    'Startup Cost': cost[0],
    'Total Cost': cost[1],
    'Plan Rows': rows,
  };
}

const pair = (
  label: string,
  sqlBefore: string,
  sqlAfter: string,
  before: object,
  after: object,
): PlanPair => ({
  label,
  sqlBefore,
  sqlAfter,
  before: explain(before),
  after: explain(after),
});

const petsOfOwner = node('Index Scan', [0.29, 8.31], 2, {
  'Index Name': 'pets_owner_id',
  'Relation Name': 'pets',
  Alias: 'p',
  'Index Cond': '(owner_id = $1)',
});
const batchKeys = Array.from({ length: 50 }, (_, i) => i + 1);

const plans301: PlanPair[] = [
  pair(
    'parent',
    'select p.id, p.name from pets p where p.owner_id = ?',
    'select p.id, p.name from pets p where p.owner_id = ?',
    petsOfOwner,
    petsOfOwner,
  ),
  pair(
    'child -> batch',
    'select v.id, v.visit_date, v.description from visits v where v.pet_id = ?',
    `select v.id, v.visit_date, v.description from visits v where v.pet_id in (${batchKeys.map(() => '?').join(', ')})`,
    node('Index Scan', [0.29, 8.31], 4, {
      'Index Name': 'visits_pet_id_idx',
      'Relation Name': 'visits',
      Alias: 'v',
      'Index Cond': '(pet_id = $1)',
    }),
    // The IN-list form of the batch (ADR 0035) puts every key of the batch on one line of the plan.
    node('Index Scan', [0.42, 24.8], 56, {
      'Index Name': 'visits_pet_id_idx',
      'Relation Name': 'visits',
      Alias: 'v',
      'Index Cond': `(pet_id = ANY ('{${batchKeys.join(',')}}'::integer[]))`,
    }),
  ),
];

/** Adds what `EXPLAIN (ANALYZE, BUFFERS)` reports for a node (ADR 0044). */
const analyzed = (
  n: Record<string, unknown>,
  ms: number,
  rows: number,
  hit: number,
  read: number,
): Record<string, unknown> => ({
  ...n,
  'Actual Startup Time': 0,
  'Actual Total Time': ms,
  'Actual Rows': rows,
  'Actual Loops': 1,
  'Shared Hit Blocks': hit,
  'Shared Read Blocks': read,
});

const ownersByName = 'select o.id, o.first_name, o.last_name from owners o where o.last_name like ?';
const plans302: PlanPair[] = [
  pair(
    'statement 1',
    ownersByName,
    ownersByName,
    analyzed(
      node('Seq Scan', [0, 2137], 120, {
        'Relation Name': 'owners',
        Alias: 'o',
        Filter: "((last_name)::text ~~ 'Dav%'::text)",
      }),
      7.912,
      114,
      1012,
      0,
    ),
    analyzed(
      node('Bitmap Heap Scan', [5.3, 412.6], 120, {
        'Relation Name': 'owners',
        Alias: 'o',
        'Recheck Cond': "((last_name)::text ~~ 'Dav%'::text)",
        Plans: [
          analyzed(
            node('Bitmap Index Scan', [0, 5.27], 120, {
              'Parent Relationship': 'Outer',
              'Index Name': 'owners_last_name_idx',
              'Index Cond': "(((last_name)::text ~>=~ 'Dav'::text) AND ((last_name)::text ~<~ 'Daw'::text))",
            }),
            0.041,
            114,
            3,
            0,
          ),
        ],
      }),
      0.318,
      114,
      58,
      0,
    ),
  ),
];

const vets = node('Seq Scan', [0, 1.06], 6, { 'Relation Name': 'vets', Alias: 'v' });
const plans303: PlanPair[] = [
  pair(
    'parent',
    'select v.id, v.first_name, v.last_name from vets v',
    'select v.id, v.first_name, v.last_name from vets v',
    vets,
    vets,
  ),
  pair(
    'child -> batch',
    'select s.id, s.name from vet_specialties vs join specialties s on s.id = vs.specialty_id where vs.vet_id = ?',
    'select vs.vet_id, s.id, s.name from vet_specialties vs join specialties s on s.id = vs.specialty_id where vs.vet_id = any (?)',
    node('Nested Loop', [0.15, 9.4], 2, {
      'Join Type': 'Inner',
      Plans: [
        node('Seq Scan', [0, 1.06], 2, {
          'Relation Name': 'vet_specialties',
          Alias: 'vs',
          Filter: '(vet_id = $1)',
        }),
        node('Index Scan', [0.15, 4.17], 1, {
          'Index Name': 'specialties_pkey',
          'Relation Name': 'specialties',
          Alias: 's',
          'Index Cond': '(id = vs.specialty_id)',
        }),
      ],
    }),
    node('Hash Join', [1.18, 2.36], 16, {
      'Join Type': 'Inner',
      'Hash Cond': '(vs.specialty_id = s.id)',
      Plans: [
        node('Seq Scan', [0, 1.1], 5, {
          'Relation Name': 'vet_specialties',
          Alias: 'vs',
          Filter: '(vet_id = ANY ($1))',
        }),
        node('Hash', [1.03, 1.03], 3, {
          Plans: [node('Seq Scan', [0, 1.03], 3, { 'Relation Name': 'specialties', Alias: 's' })],
        }),
      ],
    }),
  ),
];

const ownersAll = node('Seq Scan', [0, 2137], 10000, { 'Relation Name': 'owners', Alias: 'o' });
const plans304: PlanPair[] = [
  pair('parent', 'select o.id from owners o', 'select o.id from owners o', ownersAll, ownersAll),
  pair(
    'child -> batch',
    'select p.id, p.name from pets p where p.owner_id = ?',
    'select p.owner_id, p.id, p.name from pets p where p.owner_id = any (?)',
    petsOfOwner,
    node('Index Scan', [0.29, 41.6], 22, {
      'Index Name': 'pets_owner_id',
      'Relation Name': 'pets',
      Alias: 'p',
      'Index Cond': '(owner_id = ANY ($1))',
    }),
  ),
];

/** Numbers of the finished verifications (ratio and interval as the verdict module would store them). */
export const resultNumbers: Record<
  number,
  {
    before: number;
    after: number;
    cvBefore: number;
    cvAfter: number;
    ratio: number;
    ciLower: number;
    ciUpper: number;
    baselineCv: number;
    qBefore: number;
    qAfter: number;
    plans: PlanPair[];
  }
> = {
  301: {
    before: 14.2,
    after: 3.1,
    cvBefore: 0.03,
    cvAfter: 0.04,
    ratio: 0.2183,
    ciLower: 0.21,
    ciUpper: 0.23,
    baselineCv: 0.03,
    qBefore: 15,
    qAfter: 2,
    plans: plans301,
  },
  302: {
    before: 8.4,
    after: 7.9,
    cvBefore: 0.14,
    cvAfter: 0.18,
    ratio: 0.94,
    ciLower: 0.81,
    ciUpper: 1.09,
    baselineCv: 0.14,
    qBefore: 1,
    qAfter: 1,
    plans: plans302,
  },
  303: {
    before: 9.8,
    after: 4.6,
    cvBefore: 0.04,
    cvAfter: 0.05,
    ratio: 0.47,
    ciLower: 0.45,
    ciUpper: 0.49,
    baselineCv: 0.04,
    qBefore: 13,
    qAfter: 2,
    plans: plans303,
  },
  304: {
    before: 5.3,
    after: 5.2,
    cvBefore: 0.04,
    cvAfter: 0.04,
    ratio: 0.99,
    ciLower: 0.97,
    ciUpper: 1.02,
    baselineCv: 0.04,
    qBefore: 14,
    qAfter: 2,
    plans: plans304,
  },
};

/** The queries of one replayed request: the parent or index query, then the repeated query and its batch. */
export function queriesOf(id: number): QueryChange[] {
  const n = resultNumbers[id];
  const [first, repeated] = n?.plans ?? [];
  if (!n || !first?.sqlBefore) return [];
  if (!repeated?.sqlBefore || !repeated.sqlAfter)
    return [
      {
        label: first.label,
        sql: first.sqlBefore,
        before: { runs: 1, ms: n.before },
        after: { runs: 1, ms: n.after },
      },
    ];
  const parentMs = Math.min(n.before, n.after) * 0.3;
  const parent = { runs: 1, ms: parentMs };
  return [
    { label: 'parent', sql: first.sqlBefore, before: parent, after: parent },
    {
      label: 'child',
      sql: repeated.sqlBefore,
      before: { runs: n.qBefore - 1, ms: n.before - parentMs },
      after: null,
    },
    {
      label: 'batch',
      sql: repeated.sqlAfter,
      before: null,
      after: { runs: n.qAfter - 1, ms: n.after - parentMs },
    },
  ];
}

export function measurementsFor(id: number, repetitions: number): Measurement[] {
  const n = resultNumbers[id];
  if (!n) return [];
  const rand = seeded(id * 7919);
  const rows: Measurement[] = [];
  for (let i = 0; i < repetitions; i += 1) {
    rows.push({
      sequenceNo: rows.length + 1,
      variant: 'BEFORE',
      durationMs: logNormal(rand, n.before, n.cvBefore),
      statementCount: n.qBefore,
    });
    rows.push({
      sequenceNo: rows.length + 1,
      variant: 'AFTER',
      durationMs: logNormal(rand, n.after, n.cvAfter),
      statementCount: n.qAfter,
    });
  }
  return rows;
}

export function percentile(values: number[], p: number): number {
  const sorted = [...values].sort((a, b) => a - b);
  const index = Math.min(sorted.length - 1, Math.max(0, Math.ceil(p * sorted.length) - 1));
  return sorted[index] ?? 0;
}

export function conditions(id: number): VerificationResult['conditions'] {
  return {
    warmupRuns: 3,
    cpuLimit: 2,
    memoryLimitMb: 2048,
    latencyMs: 0.5,
    orderSeed: 4_200 + id,
    synthesisSeed: 9_100 + id,
    imageDigest: 'sha256:6f1e0c2b7d9a4e3f8b5c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6a7b8c9d0e1f2a',
    scenarioVersionId: null,
    requestsPerRun: 12,
    copyVersion: '18.0',
    serverVersion: '18.0',
    emptyQueryMs: 0.05,
    notes: [],
  };
}
