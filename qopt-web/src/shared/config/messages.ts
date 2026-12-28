/**
 * Message catalogue of the UX specification, section 5.11. Texts are copied word for word; the IDs are the
 * specification's. Change a text in the specification first, then here.
 */
export const V = {
  V01: 'Enter your e-mail address.',
  V01_USER: "Enter the user's e-mail address.",
  V02: 'Enter the e-mail address in the format name@example.com.',
  V03: 'Enter your password.',
  V04: 'Enter a project name.',
  V05: (now: number) => `Use at most 100 characters. Now: ${now}.`,
  V07: 'Enter the number of runs.',
  V08: 'Enter a whole number from 10 to 50. At least 10 runs are needed for a reliable verdict.',
  V09: 'Select a database copy.',
  V10: 'Write why you reject this suggestion (at least 10 characters). The team will see it.',
  V11: (now: number) => `Use at most 500 characters. Now: ${now}.`,
  V12: 'This file is not a pg_dump custom-format file. Create it with pg_dump -Fc and try again.',
  V13: "Enter the user's full name.",
  V14: 'Select at least one role.',
  V15: 'Use at least 7 characters with a Latin letter and a symbol.',
  V16: (name: string) => `${name} is no longer in the server folder.`,
  V17: 'No active account has this e-mail address. The person must sign up first.',
  V18: 'Enter the repository in the format owner/name.',
  V19: 'GitHub does not find this repository, or it may not be written to.',
  V20: 'Enter the token.',
  V21: 'GitHub refuses this token. It needs write access to Actions, Contents, Pull requests and Workflows.',
  V22: 'Enter labels of letters, digits, "-", "_" and ".", separated by commas.',
  V23: 'Write why the team will not fix it (at least 10 characters).',
  V24: 'Choose a repository.',
} as const;

export const ERR = {
  ERR01: 'The e-mail address or password is incorrect. Check them and try again.',
  ERR02: 'Your account is deactivated. Ask an administrator to activate it.',
  ERR03: (name: string) => `A project named "${name}" already exists. Choose another name.`,
  ERR04: 'Could not copy automatically. Select the key and press Ctrl+C (Cmd+C on Mac).',
  ERR05:
    'This project has no database copy, so the suggestion cannot be tested. Ask an administrator or a DBA to add one in Project settings > Database copies.',
  ERR06: 'This suggestion is already being verified.',
  ERR07:
    'No recorded execution of this query in the selected period can be replayed. Choose a longer period.',
  ERR08: 'You do not have permission to start a verification. Ask an administrator for the Developer role.',
  ERR09: (verb: 'accepted' | 'rejected', who: string, time: string) =>
    `This suggestion was already ${verb} by ${who} at ${time}. Reload the page to see the current decision.`,
  ERR10: (reason: string) => `The verification stopped: ${reason}. The production database was not touched.`,
  ERR11: (noun: string) => `Could not load the ${noun}. Check your connection and try again.`,
  ERR12: (reason: string) => `The verification did not start: ${reason}.`,
  ERR13: 'Connection to the platform lost. We will keep trying; your input is kept.',
  ERR14: 'This project already has this copy.',
  ERR15: 'The platform cannot restore a copy of this PostgreSQL version. Supported: 9.2 to 18.',
  ERR16: 'A user with this e-mail address already exists.',
  ERR17: 'You do not have permission to open this page. Ask an administrator if you need access.',
  ERR18: 'This page does not exist or was removed.',
  ERR19: (reference: string) =>
    `Something went wrong on our side. Try again in a minute. If it happens again, give your administrator this reference: ${reference}.`,
  ERR20: 'The server has not enough free space for this file.',
  ERR21: 'A verification uses this copy. Delete it when the verification has ended.',
  /** Title of the alert about a file over the limit of an upload (SCR-12). */
  ERR22: (name: string, size: string, limit: string) => `${name} is ${size}, the limit is ${limit}`,
  /**
   * 409 VERIFICATION_NOT_CANCELLABLE: the job started between showing the button and the click (ADR 0021 allows
   * cancelling queued jobs only). Not in the UX specification yet.
   */
  ERR_NOT_CANCELLABLE: 'The verification has already started and can no longer be cancelled.',
} as const;

export const I = {
  I01: 'Signed out',
  I02: 'Session expired',
  I03: 'Full table scans are not checked because this project has no database copy. An administrator or a DBA can add one in Project settings > Database copies.',
  I04: 'No queries yet. Check: the access key in qopt.token; qopt.enabled=true; the collector address in qopt.collector-url is reachable from the application; the application was restarted. If the key is wrong, the application log shows a warning from the collector.',
  I05: (reason: string) => `This fix cannot be tested automatically: ${reason.trim().replace(/\.+$/, '')}.`,
  /** Next to a disabled "Verify" (issues 6 and 16 of the system test). */
  I18: 'Needs the Developer, Tech lead or DBA role.',
  I19: 'Needs a database copy.',
  I06: 'Verification covers read queries in this release.',
  I07: 'Verification cancelled. Nothing was changed. You can start it again.',
  I08: 'Only suggestions with the verdict "Improves" can be accepted.',
  I09: 'You cannot deactivate your own account.',
  /** SCR-13 "Change roles" (ADR 0038). */
  I13: 'Your own account keeps the role Administrator.',
  I14: 'The user is signed out and signs in again with the new roles.',
  I10: 'Adding database copies is off on this platform: set QOPT_SNAPSHOT_UPLOAD_DIR or QOPT_SNAPSHOT_DIR.',
  /** SCR-12: the server folder works, uploads do not (ADR 0078). */
  I20: 'Upload is not available on this server yet.',
  /** A duplicate index suggestion merged into another one by migration V20 (ADR 0034). */
  I12: 'This suggestion was merged into another suggestion with the same index. Verify and decide that one.',
  /** Watch class, under 320 px (ADR 0014): a read-only status view. */
  I11: 'Status only. Open on a larger screen to act.',
} as const;

export const S = {
  S01: 'Access key copied.',
  S02: 'Copied.',
  S03: (queries: string, endpoints: number) =>
    `First queries received: ${queries} queries from ${endpoints} endpoints. Values inside queries are hidden.`,
  S04: 'Suggestion accepted. Apply the change in your code or a migration.',
  S05: 'Suggestion rejected. The reason is saved in the history.',
  S06: 'Member added.',
  S07: 'Member removed.',
  S08: 'Copy added. Suggestions can be verified now.',
  S09: 'Copy deleted.',
  S10: 'Repository connected.',
  S11: 'Marked as "Won\'t fix". New analyses keep the mark.',
  S12: 'Mark removed.',
} as const;

export const E = {
  E01: 'No projects yet. Register a project to connect your first application.',
  E03: 'No queries collected yet. Connect your application to start.',
  E04: 'No problems match these filters.',
  E05: 'No problems found in the queries of the selected period.',
  E06: 'No suggestions yet. Suggestions appear when problems are found.',
  E07: 'No verifications yet. Start one from a suggestion.',
  E08: 'No database copy',
  E09: 'No members yet.',
  E10: 'The plan is empty. Add fixes from a problem.',
} as const;

export const C = {
  C01: {
    text: 'Close without copying the key? You will need to create a new key, and the application will need the new one.',
    confirm: 'Close anyway',
    cancel: 'Go back',
  },
  C02: {
    text: 'Create a new access key? The current key stops working at once. Applications using it stop sending data until you update their settings.',
    confirm: 'Create new key',
    cancel: 'Cancel',
  },
  C03: {
    text: 'Cancel this verification? Measurements made so far are discarded.',
    confirm: 'Cancel verification',
    cancel: 'Keep running',
  },
  C04: {
    text: 'Reopen the decision? The suggestion returns to Tested (or Not tested) and can be decided again. The history keeps the old decision.',
    confirm: 'Reopen',
    cancel: 'Cancel',
  },
  C05: {
    text: 'Deactivate this user? They cannot sign in, and their history is kept.',
    confirm: 'Deactivate',
    cancel: 'Cancel',
  },
  C06: {
    text: (name: string) => `Remove ${name}? They no longer see this project.`,
    confirm: 'Remove',
    cancel: 'Cancel',
  },
  C07: {
    text: 'Disconnect the repository? The access to it is deleted here. Open pull requests stay in GitHub.',
    confirm: 'Disconnect',
    cancel: 'Cancel',
  },
  C08: {
    text: 'The mark "Won\'t fix" and its reason are removed.',
    confirm: 'Reopen',
    cancel: 'Cancel',
  },
} as const;

/** Versions page (ADR 0090). */
export const VERSIONS = {
  EMPTY_TITLE: 'No versions yet',
  EMPTY_TEXT: 'Set qopt.app-version in the application and run it or its tests.',
  ONE_VERSION: (version: string) => `Only ${version} has runs. The comparison appears with the next version.`,
  NO_RUNS: 'No runs of this kind yet.',
  NO_WORK: 'These versions have no runs to compare.',
  TWO_TEST_RUNS:
    'Runs of your tests, recorded one after the other. Machine and load may have differed, so this is not a proof.',
  VERIFIED_IN_A_TEST:
    'Both versions ran the same scenarios on one machine with the same data, in random order. The result was compared as well.',
  NOT_TESTED: 'Recorded work that sends one of the changed queries, but no test ran it.',
  MEASURED_IN_USE: 'Normal runs of both versions. Data and load may have differed, so this is not a proof.',
} as const;

/** Live page (I-15 to I-17 of the UX specification; ADR 0076). */
export const L = {
  AVERAGE: (measured: boolean) => (measured ? 'Average response' : 'Average DB time'),
  AVERAGE_HINT: (measured: boolean) =>
    measured
      ? 'Mean time of a request, from its arrival to the response. Includes all endpoints of the period.'
      : 'Mean time a request spends in the database. A newer collector also measures the whole response.',
  PARTLY_MEASURED: (measured: string, all: string) =>
    `Measured for ${measured} of ${all} requests; for the others only the database time is known.`,
  EMPTY_TITLE: 'No requests yet',
  EMPTY_TEXT: 'Start the application or its tests with the collector.',
  NO_REQUESTS: 'No requests in this period.',
  NAMED_HINT:
    'Share of the queries that belong to a request, a job, an activity, a listener or an async method. The rest is under "Other", by the code that started it.',
  NEW_HINT: 'Ran for the first time in the last 7 days.',
  GROWTH_HINT: 'Database time per run in the last 24 hours, against the 7 days before.',
  QUERIES_HINT: (runs: string) =>
    `Typical and Slowest are one recorded run each: a bar shows when the query ran, exact to a millisecond, and the gaps are the application. Average is over the last ${runs} runs of the period.`,
  NO_QUERIES: 'No queries.',
  NO_MATCH: 'No endpoint matches.',
  UNAVAILABLE_TITLE: 'Live data is unavailable.',
  UNAVAILABLE_SINCE: (time: string) => `Reconnecting automatically. The figures below are from ${time}.`,
  UNAVAILABLE_NO_DATA: 'Reconnecting automatically.',
} as const;

/** Pull request of the fix plan (ADR 0092). */
export const PR = {
  ABOUT:
    'For "Create pull request" in Fix plan: Claude Code changes the code in GitHub Actions on a new branch. Query Optimizer never merges.',
  TOKEN_HINT:
    'A fine-grained token for this repository only, with write access to Actions, Contents, Pull requests and Workflows. It is stored encrypted and never shown again.',
  APP_HINT:
    'Query Optimizer has no GitHub App yet. GitHub creates it for this platform after one click, then asks for the repositories.',
  CHOICE_HINT: 'The repositories that you gave to the GitHub App and may write to.',
  NOT_FINISHED: 'GitHub did not connect. Try again.',
  WORKFLOW_HINT:
    'A pull request adds the file .github/workflows/qopt-fix.yml. Claude Code runs there and is paid with your key, which stays in GitHub: the secret ANTHROPIC_API_KEY or CLAUDE_CODE_OAUTH_TOKEN.',
  WORKFLOW_REFUSED:
    'GitHub refused the pull request. Query Optimizer needs write access to Contents and Workflows.',
  WORKFLOW_ASK_OWNER: 'The workflow is missing. The owner of the project can add it.',
  RUNNER_HINT:
    'Labels separated by commas, such as self-hosted, linux. The machine needs Git and your build tool. Claude Code runs commands on it, so use it for private repositories only.',
  NO_SECRET: 'Pull requests are not set up on this server. In Fix plan, use Claude Code or By hand instead.',
  NOT_CONNECTED: 'Claude Code changes the code on a new branch in GitHub.',
  ASK_OWNER: 'Not connected. The owner of the project can connect a repository.',
  ONE_AT_A_TIME: 'One pull request at a time.',
  RUNNING_HINT: 'It runs in GitHub Actions of your repository. You can close this page.',
  OPEN_HINT: 'Query Optimizer reads its state from GitHub and never merges.',
  CLOSED: (number: number | null | undefined) => `Pull request #${number ?? ''} was closed without merging.`,
  FAILURE: {
    NO_ACCESS: 'GitHub refuses the access. Connect the repository again.',
    WORKFLOW_MISSING: 'GitHub did not start the workflow qopt-fix.yml. Add it in the settings.',
    RUN_FAILED: 'Claude Code did not finish. The run in GitHub shows why.',
    NOT_OPENED: 'The code is on a new branch, but GitHub did not open the pull request.',
    GITHUB_UNAVAILABLE: 'GitHub did not answer. Try again in a minute.',
  },
} as const;
