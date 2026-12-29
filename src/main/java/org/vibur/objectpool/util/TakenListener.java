/**
 * Copyright 2014 Simeon Malchev
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.vibur.objectpool.util;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static java.util.Objects.requireNonNull;
import static org.vibur.objectpool.util.ArgumentValidation.forbidIllegalArgument;

/**
 * An instance of this class can be supplied to the pool at its creation time, and its methods will be called
 * upon calling the pool take and restore operations. This listener can provide a list of all currently taken
 * objects from the pool, which can be useful for testing and debugging purposes.
 *
 * @author Simeon Malchev
 */
public class TakenListener<T> implements Listener<T> {

    private static final int DEFAULT_INITIAL_CAPACITY = 16;

    private final ConcurrentMap<IdentityKey<T>, T> taken;

    public TakenListener() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public TakenListener(int initialCapacity) {
        forbidIllegalArgument(initialCapacity < 0, "initialCapacity");
        var mapCapacity = initialCapacity >= (Integer.MAX_VALUE >>> 1)
                ? Integer.MAX_VALUE
                : (int) (initialCapacity / 0.75f) + 1;
        taken = new ConcurrentHashMap<>(mapCapacity);
    }

    @Override
    public void onTake(T object) {
        requireNonNull(object);
        taken.put(new IdentityKey<>(object), object);
    }

    @Override
    public void onRestore(T object, boolean valid) {
        requireNonNull(object);
        taken.remove(new IdentityKey<>(object));
    }

    protected T[] getTaken(T[] a) {
        return taken.values().toArray(a);
    }

    private static final class IdentityKey<T> {
        private final T ref;

        IdentityKey(T ref) {
            this.ref = ref;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof IdentityKey<?> && ref == ((IdentityKey<?>) o).ref);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(ref);
        }
    }
}
