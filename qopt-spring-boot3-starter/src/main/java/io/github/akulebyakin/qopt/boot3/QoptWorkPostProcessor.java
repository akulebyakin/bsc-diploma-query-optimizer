package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.github.akulebyakin.qopt.collector.Once;
import io.github.akulebyakin.qopt.collector.WorkKind;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.aop.framework.autoproxy.AbstractBeanFactoryAwareAdvisingPostProcessor;
import org.springframework.aop.support.AopUtils;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.SmartInstantiationAwareBeanPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.annotation.MergedAnnotations.SearchStrategy;
import org.springframework.util.ClassUtils;

/**
 * Makes every call of a scheduled job, message listener or asynchronous method a run of background work (ADR 0086).
 * Annotations are looked up by name, so Kafka, RabbitMQ and JMS stay optional.
 *
 * <p>The run surrounds {@code @Transactional}, and it is inside {@code @Async}, so that it starts on the worker thread.
 * A class that a proxy could break is left as it is; its statements then get the kind {@link WorkKind#OTHER}.
 */
class QoptWorkPostProcessor extends AbstractBeanFactoryAwareAdvisingPostProcessor
        implements SmartInstantiationAwareBeanPostProcessor {

    private static final long serialVersionUID = 1L;
    private static final Log LOG = LogFactory.getLog(QoptWorkPostProcessor.class);

    private static final String KAFKA = "org.springframework.kafka.annotation.Kafka";
    private static final String RABBIT = "org.springframework.amqp.rabbit.annotation.Rabbit";
    private static final String ASYNC = "org.springframework.scheduling.annotation.Async";

    /** Private methods with these annotations are handled before a bean is proxied. */
    private static final Set<String> BEFORE_PROXY = Set.of("org.springframework.beans.factory.annotation.Autowired",
            "org.springframework.beans.factory.annotation.Value");

    private final ConcurrentHashMap<String, Object> earlyReferences = new ConcurrentHashMap<>();

    QoptWorkPostProcessor(ObjectProvider<BackgroundRuns> runs) {
        setBeforeExistingAdvisors(true);
        setProxyTargetClass(true);
        setOrder(Ordered.LOWEST_PRECEDENCE - 1);
        WorkMethods methods = new WorkMethods();
        Supplier<BackgroundRuns> known = new Once<>(runs::getIfAvailable);
        this.advisor = new DefaultPointcutAdvisor(methods,
                (MethodInterceptor) call -> proceed(call, methods, known));
    }

    private static Object proceed(MethodInvocation call, WorkMethods methods, Supplier<BackgroundRuns> runs)
            throws Throwable {
        Object target = call.getThis();
        Work work = target == null ? null : methods.work(call.getMethod(), target.getClass()).orElse(null);
        BackgroundRuns active = work == null ? null : runs.get();
        if (active == null) {
            return call.proceed();
        }
        try (BackgroundRuns.Run run = active.start(work.kind(), work.name())) {
            try {
                return call.proceed();
            } catch (Throwable e) {
                run.failed();
                throw e;
            }
        }
    }

    /** A bean in a circular reference: others already hold what {@link #getEarlyBeanReference} returned. */
    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (beanName != null && earlyReferences.remove(beanName) != null) {
            return bean;
        }
        return advise(bean, beanName);
    }

    @Override
    public Object getEarlyBeanReference(Object bean, String beanName) {
        earlyReferences.put(beanName, bean);
        return advise(bean, beanName);
    }

    private Object advise(Object bean, String beanName) {
        try {
            return super.postProcessAfterInitialization(bean, beanName);
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("qopt collector cannot name the background work of bean '" + beanName + "': "
                    + e.getClass().getName());
            return bean;
        }
    }

    /** Called for beans without a Spring proxy: decides whether one may be created. */
    @Override
    protected boolean isEligible(Object bean, String beanName) {
        Class<?> type = bean.getClass();
        if (type.getName().startsWith("org.springframework.") || !super.isEligible(bean, beanName)) {
            return false;
        }
        String obstacle = obstacle(type);
        if (obstacle != null) {
            LOG.info("qopt collector reports the background work of " + type.getName() + " under OTHER: " + obstacle);
        }
        return obstacle == null;
    }

    /** Why a subclass proxy of the class would not start or would change its behaviour; null if it is safe. */
    static String obstacle(Class<?> type) {
        if (Proxy.isProxyClass(type) || Modifier.isFinal(type.getModifiers()) || type.isHidden()
                || ClassUtils.isCglibProxyClass(type)) {
            return "the class cannot be extended";
        }
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                int modifiers = method.getModifiers();
                if (Modifier.isStatic(modifiers) || method.isSynthetic()) {
                    continue;
                }
                if (Modifier.isPrivate(modifiers)) {
                    if (hasSpringAnnotation(method)) {
                        return "Spring calls its private method " + method.getName();
                    }
                } else if (Modifier.isFinal(modifiers)) {
                    return "its method " + method.getName() + " is final";
                }
            }
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isPublic(field.getModifiers()) && !Modifier.isStatic(field.getModifiers())) {
                    return "its field " + field.getName() + " is public";
                }
            }
        }
        return null;
    }

    private static boolean hasSpringAnnotation(Method method) {
        for (Annotation annotation : method.getAnnotations()) {
            String name = annotation.annotationType().getName();
            if (name.startsWith("org.springframework.") && !BEFORE_PROXY.contains(name)) {
                return true;
            }
        }
        return false;
    }

    /** The methods that do background work, with the kind and name of their runs. */
    private static final class WorkMethods extends StaticMethodMatcherPointcut {

        private final Map<Method, Optional<Work>> works = new ConcurrentHashMap<>();

        @Override
        public boolean matches(Method method, Class<?> targetClass) {
            return work(method, targetClass).isPresent();
        }

        Optional<Work> work(Method method, Class<?> targetClass) {
            Class<?> userClass = ClassUtils.getUserClass(targetClass);
            Method specific = AopUtils.getMostSpecificMethod(method, userClass);
            // an inherited method runs under the name of the bean's class, so it is not cached for its declaring class
            if (specific.getDeclaringClass() != userClass) {
                return describe(specific, userClass);
            }
            return works.computeIfAbsent(specific, m -> describe(m, userClass));
        }

        private static Optional<Work> describe(Method method, Class<?> userClass) {
            if (method.getDeclaringClass() == Object.class) {
                return Optional.empty();
            }
            return Optional.ofNullable(kind(method, userClass))
                    .map(kind -> new Work(kind, userClass.getSimpleName() + "." + method.getName()));
        }

        private static WorkKind kind(Method method, Class<?> userClass) {
            MergedAnnotations own = MergedAnnotations.from(method, SearchStrategy.TYPE_HIERARCHY);
            if (own.isPresent("org.springframework.scheduling.annotation.Scheduled")) {
                return WorkKind.JOB;
            }
            MergedAnnotations ofClass = MergedAnnotations.from(userClass, SearchStrategy.TYPE_HIERARCHY);
            if (own.isPresent(KAFKA + "Listener") || (own.isPresent(KAFKA + "Handler")
                    && ofClass.isPresent(KAFKA + "Listener"))) {
                return WorkKind.KAFKA;
            }
            if (own.isPresent(RABBIT + "Listener") || (own.isPresent(RABBIT + "Handler")
                    && ofClass.isPresent(RABBIT + "Listener"))) {
                return WorkKind.RABBIT;
            }
            if (own.isPresent("org.springframework.jms.annotation.JmsListener")) {
                return WorkKind.JMS;
            }
            if (own.isPresent(ASYNC) || (Modifier.isPublic(method.getModifiers()) && ofClass.isPresent(ASYNC))) {
                return WorkKind.ASYNC;
            }
            return null;
        }
    }

    private record Work(WorkKind kind, String name) {
    }
}
