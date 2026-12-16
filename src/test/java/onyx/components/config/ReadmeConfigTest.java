/*
 * Copyright (c) 2026 Mark S. Kolich
 * https://mark.koli.ch
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package onyx.components.config;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.google.common.io.Resources;
import com.typesafe.config.Config;
import com.typesafe.config.ConfigException;
import com.typesafe.config.ConfigFactory;
import onyx.AbstractOnyxTest;
import onyx.components.config.authentication.OnyxTypesafeSessionConfig;
import onyx.components.config.authentication.twofactor.OnyxTypesafeTwoFactorAuthConfig;
import onyx.components.config.authentication.webauthn.OnyxTypesafeWebAuthnConfig;
import onyx.components.config.aws.OnyxTypesafeAwsConfig;
import onyx.components.config.cache.OnyxTypesafeLocalCacheConfig;
import onyx.components.quartz.OnyxQuartzConfig;
import onyx.components.search.OnyxSearchConfig;
import onyx.components.security.OnyxSecurityConfig;
import onyx.components.storage.backup.OnyxBackupConfig;
import onyx.components.storage.filter.OnyxFilterConfig;
import onyx.components.storage.reaper.OnyxReaperConfig;
import onyx.components.storage.sizer.OnyxSizerConfig;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The example config in the README, on top of the defaults in application.conf, has to be a
 * complete config: every setting Onyx reads must have a value in one or the other. Nothing
 * checks that at startup, because a setting is only read when it is first needed, so a
 * missing one surfaces as a failed upload or a failed delete, long after.
 */
public final class ReadmeConfigTest extends AbstractOnyxTest {

    private static final String README = "README.md";
    private static final String DEFAULTS = "application.conf";

    private static final String USER_HOME_SUBSTITUTION = "${user.home}";

    private static final String SECTION_HEADING = "### Configuration";
    private static final String BLOCK_START = "```hocon\n";
    private static final String BLOCK_END = "\n```";

    /**
     * Every class that reads settings from the config.
     */
    private static final List<Class<?>> CONFIG_CLASSES = ImmutableList.of(
            OnyxSecurityConfig.class,
            OnyxTypesafeSessionConfig.class,
            OnyxTypesafeTwoFactorAuthConfig.class,
            OnyxTypesafeWebAuthnConfig.class,
            OnyxTypesafeLocalCacheConfig.class,
            OnyxTypesafeAwsConfig.class,
            OnyxQuartzConfig.class,
            OnyxSearchConfig.class,
            OnyxSizerConfig.class,
            OnyxReaperConfig.class,
            OnyxBackupConfig.class,
            OnyxFilterConfig.class);

    public ReadmeConfigTest() throws Exception {
    }

    @Test
    public void readmeExampleAndDefaultsTogetherSetEverySettingTest() throws Exception {
        final Config readmeExample = loadReadmeExample();
        final OnyxConfig onyxConfig = Mockito.mock(OnyxConfig.class);
        Mockito.when(onyxConfig.getOnyxConfig()).thenReturn(readmeExample.getConfig("onyx"));

        final List<String> missing = Lists.newArrayList();
        for (final Class<?> configClass : CONFIG_CLASSES) {
            final Object config;
            try {
                config = configClass.getConstructor(OnyxConfig.class).newInstance(onyxConfig);
            } catch (final InvocationTargetException e) {
                missing.add(configClass.getSimpleName() + ": " + e.getCause().getMessage());
                continue;
            }

            for (final Method getter : configClass.getDeclaredMethods()) {
                if (!Modifier.isPublic(getter.getModifiers()) || Modifier.isStatic(getter.getModifiers())) {
                    continue;
                }

                final ConfigException problem = readSetting(config, getter);
                if (problem != null) {
                    missing.add(configClass.getSimpleName() + "." + getter.getName() + ": " + problem.getMessage());
                }
            }
        }

        assertTrue(missing.isEmpty(), "Settings with no value:\n" + String.join("\n", missing));
    }

    @Test
    public void defaultsReachTheClasspathAsWrittenTest() throws Exception {
        final String defaults = Resources.toString(Resources.getResource(DEFAULTS), StandardCharsets.UTF_8);

        // The build filters some resources, and a substitution in the config looks just like
        // one of the build's own: filtered, this would be the home directory of whoever built.
        assertTrue(defaults.contains(USER_HOME_SUBSTITUTION), DEFAULTS + " was rewritten by the build.");
    }

    /**
     * Calls one getter, returning what the config had to say if it could not answer. A getter
     * that fails for any other reason found its setting and then could not use it, which is
     * expected of the README's placeholders (a signer key that is not a key, say).
     */
    @Nullable
    private static ConfigException readSetting(
            final Object config,
            final Method getter) throws Exception {
        final Class<?>[] parameterTypes = getter.getParameterTypes();
        final Object[] arguments;
        if (parameterTypes.length == 0) {
            arguments = new Object[0];
        } else if (parameterTypes.length == 1 && TimeUnit.class.equals(parameterTypes[0])) {
            arguments = new Object[] {TimeUnit.SECONDS};
        } else {
            throw new IllegalStateException("Do not know how to call: " + getter);
        }

        try {
            getter.invoke(config, arguments);
            return null;
        } catch (final InvocationTargetException e) {
            for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ConfigException configException) {
                    return configException;
                }
            }

            return null;
        }
    }

    private static Config loadReadmeExample() throws Exception {
        final Path readmePath = Path.of(System.getProperty("user.dir"), README);
        final String readme = Files.readString(readmePath, StandardCharsets.UTF_8);

        final int section = readme.indexOf(SECTION_HEADING);
        assertTrue(section >= 0, "No '" + SECTION_HEADING + "' section in " + readmePath);
        final int start = readme.indexOf(BLOCK_START, section);
        assertTrue(start >= 0, "No example config under '" + SECTION_HEADING + "' in " + readmePath);
        final int end = readme.indexOf(BLOCK_END, start);
        final String example = readme.substring(start + BLOCK_START.length(), end);

        // As Onyx loads it: system properties, then the file, then the defaults.
        final Config config = ConfigFactory.parseString(example)
                .withFallback(ConfigFactory.parseResources(DEFAULTS));
        return ConfigFactory.load(config);
    }

}
