package ua.tqs.joyride.support;

import java.net.ConnectException;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

import org.springframework.beans.factory.config.BeanPostProcessor;

import ua.tqs.joyride.service.health.ComponentProbe;
import ua.tqs.joyride.service.health.SystemComponent;

/**
 * Test stand-in for the components of the system health (SCRUM-46): replaces every {@link ComponentProbe} of the
 * application, so a scenario chooses which component answers, slowly or not at all, without stopping the test's
 * database or needing Keycloak. Every component answers at once until told otherwise; {@link #reset()} puts them back.
 */
public class ScriptedProbes implements BeanPostProcessor {

    private final Map<SystemComponent, Behaviour> behaviours = new EnumMap<>(SystemComponent.class);

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof ComponentProbe probe) {
            return new ScriptedProbe(probe.component());
        }
        return bean;
    }

    /** The component does not answer: its check fails with "Connection refused". */
    public synchronized void down(SystemComponent component) {
        behaviours.put(component, new Behaviour(true, Duration.ZERO));
    }

    /** The component answers, after this long. */
    public synchronized void slow(SystemComponent component, Duration takes) {
        behaviours.put(component, new Behaviour(false, takes));
    }

    /** The component answers at once. */
    public synchronized void up(SystemComponent component) {
        behaviours.remove(component);
    }

    public synchronized void reset() {
        behaviours.clear();
    }

    private synchronized Behaviour behaviourOf(SystemComponent component) {
        return behaviours.getOrDefault(component, new Behaviour(false, Duration.ZERO));
    }

    private record Behaviour(boolean down, Duration takes) {
    }

    private final class ScriptedProbe implements ComponentProbe {

        private final SystemComponent component;

        private ScriptedProbe(SystemComponent component) {
            this.component = component;
        }

        @Override
        public SystemComponent component() {
            return component;
        }

        @Override
        public void probe() throws Exception {
            Behaviour behaviour = behaviourOf(component);
            if (!behaviour.takes().isZero()) {
                // A real wait: the service measures the time itself (AC3)
                Thread.sleep(behaviour.takes());
            }
            if (behaviour.down()) {
                throw new ConnectException("Connection refused");
            }
        }
    }
}
