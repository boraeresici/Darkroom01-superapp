package org.junit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Minimal stand-in for JUnit 4's @Test, so tests taken from MIT reference repos (pmca-timelapse) run
 * unchanged without a JUnit jar. Runner: pmca.superapp.test.JUnitRunner.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Test {}
