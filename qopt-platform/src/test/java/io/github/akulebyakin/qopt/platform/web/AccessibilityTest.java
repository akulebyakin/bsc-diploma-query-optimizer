package io.github.akulebyakin.qopt.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.ColorScheme;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisRun;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.analysis.StatementRow;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Issue #63, NFR7: SCR-01, SCR-05, SCR-07 and SCR-09 in a real browser (Playwright Chromium) with the IBM Equal Access
 * engine (Apache-2.0, rule set WCAG 2.2 A and AA), in Light and Dark mode, plus automated parts of the manual pass:
 * page structure, reflow at 320 and 640 CSS px, visible focus, target size and keyboard use of dialogs and the
 * problem list. Every request of the browser is answered by MockMvc, so the real templates, CSS, JavaScript, fonts
 * and htmx run; the data are the values of the demo seed ({@code docs/database/sql/20_test_data.sql}).
 * No Docker; runs with {@code ./mvnw test}. Findings of every run are written to {@code target/a11y/}.
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class, AccessibilityTest.Fakes.class})
class AccessibilityTest {

    static final String HOST = "http://qopt.test";
    static final Path ENGINE = Path.of("src/test/resources/a11y/ibm-equal-access/ace.js");
    static final Path OUT = Path.of("target/a11y");

    /** The four screens of section 12, in the states the check covers. */
    static final Map<String, Screen> SCREENS = new LinkedHashMap<>();

    record Screen(String path, String role, String action) {
    }

    static {
        SCREENS.put("SCR-01 sign in", new Screen("/login", null, null));
        SCREENS.put("SCR-01 sign in with ERR-01", new Screen("/login?error=ERR-01", null, null));
        SCREENS.put("SCR-05 problems", new Screen("/projects/7/problems?period=7d&status=all", "DEVELOPER", null));
        SCREENS.put("SCR-05 problems with detail pane",
                new Screen("/projects/7/problems?period=7d&status=all&selected=11", "DEVELOPER", null));
        SCREENS.put("SCR-07 verify suggestion", new Screen("/projects/7/suggestions/31/verify", "DEVELOPER", null));
        SCREENS.put("SCR-07 verify suggestion with V-08",
                new Screen("/projects/7/suggestions/31/verify", "DEVELOPER", "v08"));
        SCREENS.put("SCR-09 result, tech lead", new Screen("/projects/7/verifications/100?open=runs,conditions",
                "TECH_LEAD", null));
        SCREENS.put("SCR-09 reject dialog with V-10", new Screen("/projects/7/verifications/100", "TECH_LEAD",
                "reject"));
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        InMemoryVerificationService verificationService() {
            return new InMemoryVerificationService();
        }
    }

    static Playwright playwright;
    static Browser browser;

    @Autowired
    MockMvc mvc;

    @Autowired
    InMemoryVerificationService verifications;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    ProblemBrowser problems;

    @MockitoBean
    AnalysisRepository analysis;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    AnalysisService analysisService;

    @MockitoBean
    SnapshotService snapshotService;

    @MockitoBean
    UserAdminService userAdminService;

    /**
     * Installs only Chromium (Playwright would otherwise download Chromium, Firefox and WebKit); does nothing when it
     * is installed already. Uses the driver that the Playwright CLI uses.
     */
    static void installChromium() throws IOException {
        var driver = com.microsoft.playwright.impl.driver.Driver.ensureDriverInstalled(Map.of(), false);
        ProcessBuilder install = driver.createProcessBuilder();
        install.command().addAll(List.of("install", "chromium"));
        install.inheritIO();
        try {
            int exit = install.start().waitFor();
            if (exit != 0) {
                throw new IllegalStateException("playwright install chromium failed with exit code " + exit);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @BeforeAll
    static void startBrowser() throws IOException {
        installChromium();
        playwright = Playwright.create(new Playwright.CreateOptions()
                .setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
        browser = playwright.chromium().launch();
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("environment.txt"), "Chromium " + browser.version()
                + " (Playwright for Java 1.64.0), IBM Equal Access engine 4.0.34, rule set WCAG_2_2\n");
    }

    @AfterAll
    static void stopBrowser() {
        if (browser != null) {
            browser.close();
        }
        if (playwright != null) {
            playwright.close();
        }
    }

    /** Demo seed values: project petclinic-demo, its three problems and the tested batch-fetching suggestion. */
    @BeforeEach
    void demoData() {
        Project demo = new Project(7, "petclinic-demo", Instant.parse("2026-11-20T10:00:00Z"));
        when(projects.list()).thenReturn(List.of(demo));
        when(analysis.projectExists(7)).thenReturn(true);
        when(analysis.latestRun(7)).thenReturn(Optional.of(new AnalysisRun(2L, 7, Instant.parse("2026-11-21T10:20:00Z"),
                Instant.parse("2026-11-21T10:21:00Z"), 1026, 74, 8, 10000, "PARTIAL", "stopped at the planning time limit",
                5, 1, 2, 1, 3)));
        var showOwner = new StatementRow.Location("org.springframework.samples.petclinic.owner.OwnerController",
                "showOwner", 165);
        var findForm = new StatementRow.Location("org.springframework.samples.petclinic.owner.OwnerController",
                "processFindForm", 98);
        var visits = new ProblemBrowser.Row(11, "N_PLUS_ONE", "OPEN", "GET /owners/{ownerId}",
                "select v.pet_id,v.id,v.visit_date,v.description from visits v where v.pet_id=? order by v.visit_date",
                360, 0.8913, showOwner, "visits", 12, 0, 0, null);
        var owners = new ProblemBrowser.Row(12, "FULL_SCAN", "OPEN", "GET /owners",
                "select o.id,o.first_name,o.last_name from owners o where o.last_name like ? escape ?", 40, 0.48,
                findForm, "owners", 0, 100010, 500, "((last_name)::text ~~ 'a%'::text)");
        var visitsOld = new ProblemBrowser.Row(13, "N_PLUS_ONE", "NOT_DETECTED", "GET /owners",
                "select v.pet_id,v.id,v.visit_date,v.description from visits v where v.pet_id=? order by v.visit_date",
                360, 0.09, findForm, "visits", 9, 0, 0, null);
        when(problems.list(eq(7L), any())).thenReturn(List.of(visits, owners, visitsOld));
        when(problems.endpoints(7)).thenReturn(List.of("GET /owners", "GET /owners/{ownerId}"));
        when(problems.hasStatements(7)).thenReturn(true);
        when(problems.problem(7, 11)).thenReturn(Optional.of(visits));
        when(problems.requestStrip(7, 11)).thenReturn(new ProblemBrowser.RequestStrip(List.of(false, true, true, true,
                true, true, true, true, true, true, true, true, true)));
        when(problems.suggestions(anyLong(), anyLong())).thenReturn(List.of(new ProblemBrowser.Suggestion(31,
                "N_PLUS_ONE_FIX", "VERIFIED", "Batch fetching for Pet.visits", "@BatchSize(size = 20) on Pet.visits",
                false, 100L, "IMPROVES")));

        verifications.reset();
        verifications.addSuggestion(31, "VERIFIED", false);
        verifications.snapshots.add(new VerificationService.Snapshot(5, "petclinic-2026-11-01.dump", 52_428_800,
                "18.0", Instant.parse("2026-11-03T15:52:00Z")));
        verifications.put(100, 31, "DONE", null,
                new VerificationService.Verdict("IMPROVES", 0.122, 0.118, 0.126, 0.04));
    }

    // ------------------------------------------------------------------ browser plumbing

    private static PlatformUser as(String role) {
        return new PlatformUser(4, "tester@example.org", "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)), "Timur Lead");
    }

    /** Answers a browser request with MockMvc, as the signed-in user of the screen. */
    private void serve(Route route, String role) {
        try {
            var request = route.request();
            URI uri = URI.create(request.url());
            String target = uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            MockHttpServletRequestBuilder builder = MockMvcRequestBuilders
                    .request(HttpMethod.valueOf(request.method()), URI.create(target));
            request.headers().forEach((k, v) -> {
                if (k.toLowerCase().startsWith("hx-") || k.equalsIgnoreCase("content-type")) {
                    builder.header(k, v);
                }
            });
            if (request.postDataBuffer() != null) {
                builder.content(request.postDataBuffer());
            }
            if (role != null) {
                builder.with(user(as(role)));
            }
            if (!"GET".equals(request.method())) {
                builder.with(csrf());
            }
            MockHttpServletResponse response = mvc.perform(builder).andReturn().getResponse();
            Map<String, String> headers = new LinkedHashMap<>();
            for (String name : response.getHeaderNames()) {
                headers.put(name, String.join(", ", response.getHeaders(name)));
            }
            if (response.getContentType() != null) {
                headers.put("Content-Type", response.getContentType());
            }
            route.fulfill(new Route.FulfillOptions().setStatus(response.getStatus()).setHeaders(headers)
                    .setBodyBytes(response.getContentAsByteArray()));
        } catch (Exception e) {
            route.abort();
            throw new IllegalStateException(e);
        }
    }

    private Page open(Screen screen, ColorScheme scheme, int width, int height) {
        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setViewportSize(width, height).setColorScheme(scheme).setBaseURL(HOST));
        context.route(HOST + "/**", route -> serve(route, screen.role()));
        Page page = context.newPage();
        page.navigate(HOST + screen.path());
        page.waitForLoadState();
        if ("v08".equals(screen.action())) {
            page.fill("#runs", "9");
            page.click(".verify-form button[type=submit]");
            page.waitForSelector("#runs-error:not([hidden])");
        } else if ("reject".equals(screen.action())) {
            page.click("button[data-dialog-open=reject-dialog]");
            page.fill("#reject-reason", "too slow");
            page.waitForSelector("#reject-dialog[open]");
        }
        settle(page);
        return page;
    }

    /** Waits until the entrance motion (section 6.7) has finished, so checks see the resting state. */
    private static void settle(Page page) {
        page.waitForFunction("""
                () => document.getAnimations().every(a => a.playState !== 'running'
                  || a.effect.getComputedTiming().iterations === Infinity)""");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> findings(Page page) {
        page.addScriptTag(new Page.AddScriptTagOptions().setPath(ENGINE));
        Object result = page.evaluate("""
                async () => {
                  const report = await new ace.Checker().check(document, ["WCAG_2_2"]);
                  // proof that the rules ran: the number of all results, passes included, comes first
                  // the engine reports value = [VIOLATION | RECOMMENDATION | INFORMATION, PASS | FAIL | POTENTIAL | MANUAL]
                  const level = v => v[0] === "VIOLATION" && v[1] === "FAIL" ? "violation"
                    : v[0] === "VIOLATION" && v[1] === "POTENTIAL" ? "potentialviolation"
                    : v[1] === "MANUAL" ? "manual" : null;
                  return [{ level: "count", rule: String(report.results.length) }].concat(report.results
                    .filter(r => level(r.value) !== null)
                    .map(r => ({ level: level(r.value), rule: r.ruleId, message: r.message, path: r.path.dom })));
                }""");
        return (List<Map<String, Object>>) result;
    }

    private static void record(String name, ColorScheme scheme, List<Map<String, Object>> findings) throws IOException {
        StringBuilder text = new StringBuilder();
        findings.forEach(f -> text.append(f.get("level")).append('\t').append(f.get("rule")).append('\t')
                .append(f.get("message")).append('\t').append(f.get("path")).append('\n'));
        String file = name.replaceAll("[^A-Za-z0-9-]+", "-") + "-" + scheme.name().toLowerCase() + ".tsv";
        Files.writeString(OUT.resolve(file), text.toString(), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ automated check (NFR7, row 25)

    @Test
    void noViolationsOnTheFourScreensInBothModes() throws IOException {
        List<String> violations = new ArrayList<>();
        for (var entry : SCREENS.entrySet()) {
            for (ColorScheme scheme : List.of(ColorScheme.LIGHT, ColorScheme.DARK)) {
                Page page = open(entry.getValue(), scheme, 1440, 900);
                List<Map<String, Object>> all = findings(page);
                assertThat(Integer.parseInt((String) all.getFirst().get("rule")))
                        .as(entry.getKey() + ": rules ran").isGreaterThan(50);
                List<Map<String, Object>> found = all.subList(1, all.size());
                record(entry.getKey(), scheme, found);
                found.stream().filter(f -> "violation".equals(f.get("level")))
                        .forEach(f -> violations.add(entry.getKey() + " (" + scheme + "): " + f.get("rule") + " - "
                                + f.get("message") + " at " + f.get("path")));
                page.context().close();
            }
        }
        assertThat(violations).as("WCAG 2.2 violations").isEmpty();
    }

    /** Negative control: the engine reports known faults, so "no violations" above is a real result. */
    @Test
    void engineFindsKnownFaults() {
        BrowserContext context = browser.newContext();
        Page page = context.newPage();
        page.setContent("""
                <!DOCTYPE html><html lang="en"><head><title>Control</title></head><body><main>
                <h1>Control</h1><img src="data:image/gif;base64,R0lGODlhAQABAAAAACw="><input type="text">
                <p style="color:#bbb;background:#fff">Low contrast text</p></main></body></html>""");
        List<Map<String, Object>> all = findings(page);
        List<Object> rules = all.subList(1, all.size()).stream().filter(f -> "violation".equals(f.get("level")))
                .map(f -> f.get("rule")).toList();
        assertThat(rules).as("faults found in the control page").hasSizeGreaterThanOrEqualTo(3);
        context.close();
    }

    // ------------------------------------------------------------------ automated parts of the manual pass

    /** Rows 9, 10, 22: lang, one h1, headings in order, page title, main landmark, skip link on shell pages. */
    @Test
    void structureOfEveryScreen() {
        for (var entry : SCREENS.entrySet()) {
            Page page = open(entry.getValue(), ColorScheme.LIGHT, 1440, 900);
            String name = entry.getKey();
            assertThat(page.evaluate("document.documentElement.lang")).as(name).isEqualTo("en");
            assertThat(page.locator("h1").count()).as(name + ": one h1").isEqualTo(1);
            assertThat(page.title()).as(name + ": title").endsWith("Query Optimizer");
            assertThat(page.locator("main").count()).as(name + ": main").isEqualTo(1);
            Object jump = page.evaluate("""
                    () => { let prev = 1, bad = null;
                      for (const h of document.querySelectorAll('h1,h2,h3,h4,h5,h6')) {
                        if (h.closest('dialog:not([open])') || !h.offsetParent) continue;
                        const l = +h.tagName[1]; if (l > prev + 1) bad = h.tagName + ' ' + h.textContent.trim();
                        prev = l; }
                      return bad; }""");
            assertThat(jump).as(name + ": heading level skipped").isNull();
            if (entry.getValue().role() != null && entry.getValue().action() == null) {
                assertThat(page.locator("nav[aria-label=Sections]").count()).as(name + ": navigation").isEqualTo(1);
                // the sidebar is a complementary region; its name must not be confused with the main landmark
                assertThat(page.locator("aside.sidebar[aria-label=Sidebar]").count()).as(name + ": sidebar name").isEqualTo(1);
                page.keyboard().press("Tab");
                assertThat(page.evaluate("document.activeElement.className")).as(name + ": first Tab")
                        .isEqualTo("skip-link");
            }
            page.context().close();
        }
    }

    /** Row 5: no horizontal page scroll at 320 CSS px (400% of 1280) and 640 CSS px (200%). */
    @Test
    void contentReflowsAt320And640Pixels() {
        for (int width : List.of(320, 640)) {
            for (var entry : SCREENS.entrySet()) {
                Page page = open(entry.getValue(), ColorScheme.LIGHT, width, 800);
                Object overflow = page.evaluate("""
                        () => document.documentElement.scrollWidth - document.documentElement.clientWidth""");
                assertThat(((Number) overflow).intValue()).as(entry.getKey() + " at " + width + " px").isLessThanOrEqualTo(0);
                page.context().close();
            }
        }
    }

    /**
     * Row 7: every element reached with Tab shows a focus indicator (outline or ring) and is not covered by another
     * element (sticky sidebar, panes, banners, toasts), checked at the centre of the element (WCAG 2.4.11).
     */
    @Test
    void focusIsVisibleOnEveryTabStop() {
        for (String name : List.of("SCR-01 sign in", "SCR-05 problems with detail pane", "SCR-07 verify suggestion",
                "SCR-09 result, tech lead")) {
            Page page = open(SCREENS.get(name), ColorScheme.LIGHT, 1440, 900);
            List<String> missing = new ArrayList<>();
            for (int i = 0; i < 60; i++) {
                page.keyboard().press("Tab");
                Object r = page.evaluate("""
                        () => { const a = document.activeElement; if (!a || a === document.body) return null;
                          const s = getComputedStyle(a);
                          const ring = (s.outlineStyle !== 'none' && parseFloat(s.outlineWidth) > 0) || s.boxShadow !== 'none';
                          const holder = a.closest('.control, .filter');
                          const hs = holder && getComputedStyle(holder);
                          const holderRing = hs && ((hs.outlineStyle !== 'none' && parseFloat(hs.outlineWidth) > 0) || hs.boxShadow !== 'none');
                          return ring || holderRing ? '' : (a.tagName + '.' + a.className + ' ' + (a.textContent || a.name || '').trim().slice(0, 30)); }""");
                if (r != null && !"".equals(r)) {
                    missing.add((String) r);
                }
                Object covered = page.evaluate("""
                        () => { const a = document.activeElement; if (!a || a === document.body) return null;
                          const r = a.getBoundingClientRect(); if (!r.width || !r.height) return null;
                          const x = Math.min(Math.max(r.left + r.width / 2, 0), innerWidth - 1);
                          const y = Math.min(Math.max(r.top + r.height / 2, 0), innerHeight - 1);
                          const hit = document.elementFromPoint(x, y);
                          return !hit || a.contains(hit) || hit.contains(a) || hit.closest('label') === a.closest('label')
                            ? null : 'covered: ' + a.tagName + ' ' + (a.textContent || a.id).trim().slice(0, 30)
                                + ' by ' + hit.tagName + '.' + hit.className; }""");
                if (covered != null) {
                    missing.add((String) covered);
                }
            }
            assertThat(missing).as(name + ": focus not visible").isEmpty();
            page.context().close();
        }
    }

    /** Row 11: buttons, icon buttons, checkboxes, selects and inputs are at least 24 x 24 px. */
    @Test
    void targetsAreAtLeast24Pixels() {
        for (var entry : SCREENS.entrySet()) {
            Page page = open(entry.getValue(), ColorScheme.LIGHT, 1440, 900);
            Object small = page.evaluate("""
                    () => [...document.querySelectorAll('button, .btn, input:not([type=hidden]), select, textarea, summary, [role=tab]')]
                      .filter(e => e.offsetParent && !e.closest('dialog:not([open])'))
                      .map(e => { const r = e.getBoundingClientRect(); return { e, w: r.width, h: r.height }; })
                      .filter(x => x.w < 24 || x.h < 24)
                      .filter(x => !(x.e.type === 'checkbox' && x.e.closest('label')))
                      .map(x => x.e.tagName + '.' + x.e.className + ' ' + Math.round(x.w) + 'x' + Math.round(x.h))""");
            assertThat((List<?>) small).as(entry.getKey() + ": targets under 24 px").isEmpty();
            page.context().close();
        }
    }

    /** Row 4 (1.4.12): with the text spacing of the success criterion nothing overflows the page width. */
    @Test
    void textSpacingCanBeIncreased() {
        for (var entry : SCREENS.entrySet()) {
            Page page = open(entry.getValue(), ColorScheme.LIGHT, 1280, 800);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("""
                    * { line-height: 1.5 !important; letter-spacing: 0.12em !important; word-spacing: 0.16em !important; }
                    p { margin-bottom: 2em !important; }"""));
            Object overflow = page.evaluate("document.documentElement.scrollWidth - document.documentElement.clientWidth");
            assertThat(((Number) overflow).intValue()).as(entry.getKey() + " with text spacing").isLessThanOrEqualTo(0);
            page.context().close();
        }
    }

    /**
     * Row 23 and section 6.7: motion uses the tokens (120, 180 and 200 ms), no animation is longer than 200 ms, charts
     * and numbers never move, and with "reduce motion" every duration is 0 and the spinner stops.
     */
    @Test
    void motionIsShortAndStopsWithReduceMotion() {
        for (var reduce : List.of(com.microsoft.playwright.options.ReducedMotion.NO_PREFERENCE,
                com.microsoft.playwright.options.ReducedMotion.REDUCE)) {
            boolean off = reduce == com.microsoft.playwright.options.ReducedMotion.REDUCE;
            BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                    .setViewportSize(1440, 900).setReducedMotion(reduce).setBaseURL(HOST));
            context.route(HOST + "/**", route -> serve(route, "TECH_LEAD"));
            Page page = context.newPage();
            page.navigate(HOST + SCREENS.get("SCR-09 result, tech lead").path());
            Object tokens = page.evaluate("""
                    () => { const s = getComputedStyle(document.documentElement);
                      return ['fast', 'dialog', 'base'].map(t => s.getPropertyValue('--motion-duration-' + t).trim()).join(' '); }""");
            assertThat(tokens).as("motion tokens").isEqualTo(off ? "0ms 0ms 0ms" : "120ms 180ms 200ms");
            // what runs while the result loads and the reject dialog opens
            page.click("button[data-dialog-open=reject-dialog]");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> running = (List<Map<String, Object>>) page.evaluate("""
                    () => document.getAnimations().filter(a => a.effect.getComputedTiming().iterations !== Infinity)
                      .map(a => { const t = a.effect.target; const el = t && (t.nodeType === 1 ? t : null);
                        return { duration: a.effect.getComputedTiming().duration,
                                 where: el ? el.tagName + '.' + el.className : String(t),
                                 chart: !!(el && el.closest('svg.chart, .metrics, .key-numbers, .share')) }; })""");
            for (Map<String, Object> a : running) {
                assertThat(((Number) a.get("duration")).doubleValue()).as("duration of " + a.get("where"))
                        .isLessThanOrEqualTo(off ? 0.01 : 200);
                assertThat(a.get("chart")).as("chart or number animated: " + a.get("where")).isEqualTo(false);
            }
            Object button = page.evaluate("getComputedStyle(document.querySelector('.btn')).transitionDuration");
            assertThat((String) button).as("button feedback").startsWith(off ? "1e-05s" : "0.12s");
            Object dialog = page.evaluate("getComputedStyle(document.querySelector('#reject-dialog')).transitionDuration");
            assertThat((String) dialog).as("dialog").startsWith(off ? "1e-05s" : "0.18s");
            Object spinner = page.evaluate("""
                    () => { const s = document.createElement('span'); s.className = 'icon spin'; document.body.append(s);
                      return getComputedStyle(s).animationDuration; }""");
            if (off) {
                assertThat((String) spinner).isIn("0.01ms", "1e-05s", "0s");
            }
            context.close();
        }
    }

    /**
     * Rows 12, 17, 18: hints and errors linked with aria-describedby to existing elements; status regions present;
     * the request strip and both charts have a text alternative and the runs have a table.
     */
    @Test
    void relationshipsAndTextAlternatives() {
        for (var entry : SCREENS.entrySet()) {
            Page page = open(entry.getValue(), ColorScheme.LIGHT, 1440, 900);
            Object broken = page.evaluate("""
                    () => [...document.querySelectorAll('[aria-describedby]')].flatMap(e =>
                      e.getAttribute('aria-describedby').split(/\\s+/).filter(id => !document.getElementById(id))
                        .map(id => e.id + ' -> ' + id))""");
            assertThat((List<?>) broken).as(entry.getKey() + ": aria-describedby targets").isEmpty();
            if (entry.getValue().role() != null) {
                assertThat(page.locator("#toast-region[aria-live=polite]").count()).as(entry.getKey()).isEqualTo(1);
                assertThat(page.locator("#connection-banner[role=alert]").count()).as(entry.getKey()).isEqualTo(1);
            }
            page.context().close();
        }
        Page pane = open(SCREENS.get("SCR-05 problems with detail pane"), ColorScheme.LIGHT, 1440, 900);
        assertThat(pane.getAttribute(".strip", "role")).isEqualTo("img");
        assertThat(pane.getAttribute(".strip", "aria-label")).contains("13 queries; queries 2-13 are the same repeated query");
        assertThat(pane.locator("#problem-workspace[aria-live=polite]").count()).isEqualTo(1);
        pane.context().close();
        Page result = open(SCREENS.get("SCR-09 result, tech lead"), ColorScheme.LIGHT, 1440, 900);
        assertThat(result.locator("svg.chart[role=img]").count()).isEqualTo(2);
        assertThat(result.locator("svg.chart desc").count()).isEqualTo(2);
        assertThat(result.locator("details[data-detail=runs] table tbody tr").count()).isEqualTo(20);
        result.context().close();
    }

    /** Rows 6, 8, 16: keyboard use of sign-in, the problem list and a dialog; Esc closes; focus returns. */
    @Test
    void keyboardOnlyUse() {
        Page login = open(SCREENS.get("SCR-01 sign in"), ColorScheme.LIGHT, 1440, 900);
        List<String> order = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            login.keyboard().press("Tab");
            order.add((String) login.evaluate("document.activeElement.id || document.activeElement.textContent.trim()"));
        }
        assertThat(order).containsExactly("email", "password", "Show", "Sign in");
        assertThat(login.getAttribute("#email", "autocomplete")).isEqualTo("username");
        assertThat(login.getAttribute("#password", "autocomplete")).isEqualTo("current-password");
        login.context().close();

        // SCR-05, row 20: changing a filter updates the table in place and focus stays on the filter
        Page filters = open(SCREENS.get("SCR-05 problems"), ColorScheme.LIGHT, 1440, 900);
        filters.focus("select[name=type]");
        var swap = filters.waitForResponse(r -> r.url().contains("type=FULL_SCAN"), () ->
                filters.selectOption("select[name=type]", "FULL_SCAN"));
        assertThat(swap.status()).isEqualTo(200);
        filters.waitForTimeout(300);
        assertThat(filters.evaluate("document.activeElement.name")).isEqualTo("type");
        assertThat(filters.url()).contains("type=FULL_SCAN");
        filters.context().close();

        // SCR-05: Enter on a problem opens the pane, Escape closes it and focus returns to the row
        Page list = open(SCREENS.get("SCR-05 problems"), ColorScheme.LIGHT, 1440, 900);
        list.focus("#row-11");
        list.keyboard().press("Enter");
        list.waitForSelector("[data-pane]");
        list.keyboard().press("Escape");
        list.waitForSelector("[data-pane]", new Page.WaitForSelectorOptions()
                .setState(com.microsoft.playwright.options.WaitForSelectorState.DETACHED));
        list.waitForFunction("document.activeElement && document.activeElement.id === 'row-11'");
        list.context().close();

        // SCR-09: the reject dialog opens with Enter, keeps focus inside, closes with Escape, focus returns
        Page result = open(SCREENS.get("SCR-09 result, tech lead"), ColorScheme.LIGHT, 1440, 900);
        result.focus("button[data-dialog-open=reject-dialog]");
        result.keyboard().press("Enter");
        result.waitForSelector("#reject-dialog[open]");
        for (int i = 0; i < 8; i++) {
            result.keyboard().press("Tab");
            // the page behind a modal dialog is inert: focus is in the dialog, or briefly in the browser's own
            // controls (reported as body) on its way back to the first field, never on the page behind
            assertThat(result.evaluate("""
                    !!document.activeElement.closest('#reject-dialog') || document.activeElement === document.body"""))
                    .as("focus never on the page behind the dialog").isEqualTo(true);
        }
        result.keyboard().press("Escape");
        assertThat(result.evaluate("document.querySelector('#reject-dialog').open")).isEqualTo(false);
        assertThat(result.evaluate("document.activeElement.getAttribute('data-dialog-open')"))
                .isEqualTo("reject-dialog");
        result.context().close();
    }
}
