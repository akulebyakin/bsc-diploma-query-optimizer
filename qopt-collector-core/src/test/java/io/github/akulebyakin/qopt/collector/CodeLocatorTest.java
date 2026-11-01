package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.collector.CodeLocator.Frame;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CodeLocatorTest {

    private final CodeLocator locator = new CodeLocator(List.of("org.springframework.samples.petclinic", " com.acme. "));

    @Test
    void returnsFirstApplicationFrameSkippingFrameworkAndProxies() {
        Stream<Frame> stack = Stream.of(
                new Frame("io.github.akulebyakin.qopt.collector.StatementListener", "afterQuery", 10),
                new Frame("net.ttddyy.dsproxy.proxy.StatementProxyLogic", "invoke", 20),
                new Frame("jdk.proxy2.$Proxy42", "executeQuery", -1),
                new Frame("org.hibernate.sql.exec.internal.JdbcSelectExecutorStandardImpl", "executeQuery", 30),
                new Frame("org.springframework.samples.petclinic.owner.OwnerRepository$$SpringCGLIB$$0", "findByLastName", -1),
                new Frame("org.springframework.samples.petclinic.owner.Pet$HibernateProxy$abc", "getVisits", -1),
                new Frame("org.springframework.samples.petclinic.owner.OwnerController", "processFindForm", 112),
                new Frame("org.springframework.samples.petclinic.PetClinicApplication", "main", 5));
        assertThat(locator.locate(stack)).isEqualTo(
                new CodeLocation("org.springframework.samples.petclinic.owner.OwnerController", "processFindForm", 112));
    }

    @Test
    void packagePrefixMustMatchWholeSegment() {
        assertThat(locator.isApplicationFrame(new Frame("com.acmesoft.Foo", "bar", 1))).isFalse();
        assertThat(locator.isApplicationFrame(new Frame("com.acme.Foo", "bar", 1))).isTrue();
    }

    @Test
    void onlyRealJdkProxyClassesAreSkipped() {
        assertThat(locator.isApplicationFrame(new Frame("com.acme.Foo$ProxyHelper", "bar", 1))).isTrue();
        assertThat(locator.isApplicationFrame(new Frame("com.acme.ProxyFactory", "bar", 1))).isTrue();
        assertThat(locator.isApplicationFrame(new Frame("com.acme.$Proxy12", "bar", 1))).isFalse();
        assertThat(locator.isApplicationFrame(new Frame("com.acme.Foo$$SpringCGLIB$$0", "bar", 1))).isFalse();
    }

    @Test
    void unknownLineBecomesMinusOne() {
        CodeLocation location = locator.locate(Stream.of(new Frame("com.acme.Foo", "bar", 0)));
        assertThat(location.lineNumber()).isEqualTo(-1);
    }

    @Test
    void noMatchOrNoPackagesGivesNull() {
        assertThat(locator.locate(Stream.of(new Frame("org.hibernate.Session", "find", 1)))).isNull();
        assertThat(new CodeLocator(List.of()).locate()).isNull();
    }

    @Test
    void collectorFramesAreNeverApplicationFrames() {
        CodeLocator broad = new CodeLocator(List.of("io.github.akulebyakin"));
        assertThat(broad.isApplicationFrame(new Frame(CodeLocator.class.getName(), "locate", 1))).isFalse();
        // on a real stack the innermost frames belong to the collector and this test class; both are skipped
        assertThat(broad.locate()).isNull();
    }
}
