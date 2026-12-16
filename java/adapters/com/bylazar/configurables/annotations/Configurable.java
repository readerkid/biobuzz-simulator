package com.bylazar.configurables.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

/** Marks the same configurable classes in the desktop source build. */
@Target(ElementType.TYPE)
public @interface Configurable {
}
