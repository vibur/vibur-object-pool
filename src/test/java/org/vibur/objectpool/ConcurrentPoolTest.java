/**
 * Copyright 2013 Simeon Malchev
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

package org.vibur.objectpool;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.vibur.objectpool.util.ConcurrentLinkedDequeCollection;
import org.vibur.objectpool.util.ConcurrentLinkedQueueCollection;
import org.vibur.objectpool.util.TakenListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * @author Simeon Malchev
 */
public class ConcurrentPoolTest {

    private PoolService<Object> pool = null;

    @AfterEach
    public void tearDown() {
        if (pool != null ) {
            pool.terminate();
        }
        pool = null;
    }

    @Test
    public void testSimpleTakes() {
        pool = new ConcurrentPool<>(new ConcurrentLinkedQueueCollection<>(), new SimpleObjectFactory(), 1, 3, false);

        var obj1 = pool.take();
        var obj2 = pool.take();
        var obj3 = pool.take();
        var obj4 = pool.tryTake();

        assertNotNull(obj1);
        assertNotNull(obj2);
        assertNotNull(obj3);
        assertNull(obj4);

        pool.restore(obj1);
        pool.restore(obj2);
        pool.restore(obj3);

        assertThrows(NullPointerException.class, () -> pool.restore(null));
    }

    @Test
    public void testInterrupted() {
        pool = new ConcurrentPool<>(new ConcurrentLinkedQueueCollection<>(), new SimpleObjectFactory(), 1, 3, false);

        Thread.currentThread().interrupt();
        var obj1 = pool.take();

        assertNull(obj1);
        assertTrue(Thread.interrupted()); // clears the interrupted flag in order to not affect subsequent tests
    }

    @Test
    public void testSimpleMetrics() {
        pool = new ConcurrentPool<>(new ConcurrentLinkedQueueCollection<>(), new SimpleObjectFactory(), 1, 10, false);

        // tests the initial pool state
        assertFalse(pool.isTerminated());
        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(1, pool.createdTotal());
        assertEquals(1, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // takes one object and test
        var obj1 = pool.take();
        assertNotNull(obj1);
        assertEquals(1, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(9, pool.remainingCapacity());
        assertEquals(1, pool.taken());

        // restores one object and test
        pool.restore(obj1);
        assertEquals(1, pool.createdTotal());
        assertEquals(1, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // takes all objects and test
        var objs = new Object[10];
        for (var i = 0; i < 10; i++) {
            objs[i] = pool.take();
            assertNotNull(objs[i]);
        }
        obj1 = pool.tryTake();
        assertNull(obj1);
        assertEquals(10, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(0, pool.remainingCapacity());
        assertEquals(10, pool.taken());

        // restores the first 6 objects and test
        for (var i = 0; i < 6; i++) {
            pool.restore(objs[i]);
        }
        assertEquals(10, pool.createdTotal());
        assertEquals(6, pool.remainingCreated());
        assertEquals(6, pool.remainingCapacity());
        assertEquals(4, pool.taken());

        // restores the remaining 4 objects and test
        for (var i = 6; i < 10; i++) {
            pool.restore(objs[i]);
        }
        assertEquals(10, pool.createdTotal());
        assertEquals(10, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // terminates the pool and test
        pool.terminate();
        assertTrue(pool.isTerminated());
        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(0, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(0, pool.remainingCapacity());
        assertEquals(0, pool.taken());
    }

    @Test
    public void testSimpleMetricsWhenExceptionIsThrownFromObjectFactory() {
        var objectFactory = new ExceptionThrowingObjectFactory();
        pool = new ConcurrentPool<>(new ConcurrentLinkedQueueCollection<>(), objectFactory, 1, 10, false);

        // tests the initial pool state
        assertFalse(pool.isTerminated());
        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(1, pool.createdTotal());
        assertEquals(1, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        objectFactory.throwInReadyToTake = true;
        // tries to take one object and test
        try {
            pool.take();
            fail("Exception expected");
        } catch (Exception e) {
            assertSame(Exception.class, e.getClass());
            assertEquals("undeclared checked exception thrown for testing purposes", e.getMessage());
        }
        assertEquals(0, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        objectFactory.throwInReadyToTake = false;
        // takes one object and test
        var obj1 = pool.take();
        assertNotNull(obj1);
        assertEquals(1, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(9, pool.remainingCapacity());
        assertEquals(1, pool.taken());

        // tries to restore the taken object and test
        objectFactory.throwInReadyToRestore = true;
        try {
            pool.restore(obj1);
            fail("RuntimeException expected");
        } catch (RuntimeException e) {
            assertSame(RuntimeException.class, e.getClass());
            assertEquals("runtime exception thrown for testing purposes", e.getMessage());
        }
        assertEquals(0, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // terminates the pool and test
        pool.terminate();
        assertTrue(pool.isTerminated());
        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(0, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(0, pool.remainingCapacity());
        assertEquals(0, pool.taken());
    }

    @Test
    public void testPoolReductions() {
        pool = new ConcurrentPool<>(new ConcurrentLinkedDequeCollection<>(), new SimpleObjectFactory(), 1, 10, false);

        // takes all objects and test
        var objs = new Object[10];
        for (var i = 0; i < 10; i++) {
            objs[i] = pool.take();
            assertNotNull(objs[i]);
        }
        var obj1 = pool.tryTake();
        assertNull(obj1);

        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(10, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(0, pool.remainingCapacity());
        assertEquals(10, pool.taken());

        // restores all objects and test
        for (var i = 0; i < 10; i++) {
            pool.restore(objs[i]);
        }
        assertEquals(10, pool.createdTotal());
        assertEquals(10, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // reduce the number of the created objects in the pool BY 5 and test
        var reduction = pool.reduceCreatedBy(5, false);
        assertEquals(5, reduction);

        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(5, pool.createdTotal());
        assertEquals(5, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // now takes again all objects
        for (var i = 0; i < 10; i++) {
            objs[i] = pool.take();
            assertNotNull(objs[i]);
        }
        obj1 = pool.tryTake();
        assertNull(obj1);
        // then restores again all objects and test
        for (var i = 0; i < 10; i++) {
            pool.restore(objs[i]);
        }

        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(10, pool.createdTotal());
        assertEquals(10, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // reduce the number of the created objects in the pool TO 3 and test
        reduction = pool.reduceCreatedTo(3, false);
        assertEquals(7, reduction);

        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(3, pool.createdTotal());
        assertEquals(3, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // drain all created objects from the pool and test
        var drained = pool.drainCreated();
        assertEquals(3, drained);

        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(0, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(10, pool.remainingCapacity());
        assertEquals(0, pool.taken());

        // now takes 5 objects and test
        for (var i = 0; i < 5; i++) {
            objs[i] = pool.take();
            assertNotNull(objs[i]);
        }
        assertEquals(1, pool.initialSize());
        assertEquals(10, pool.maxSize());

        assertEquals(5, pool.createdTotal());
        assertEquals(0, pool.remainingCreated());
        assertEquals(5, pool.remainingCapacity());
        assertEquals(5, pool.taken());
    }

    @Test
    public void testNoValidations() {
        pool = new ConcurrentPool<>(new ConcurrentLinkedDequeCollection<>(), new SimpleObjectFactory(), 1, 2, false);

        // takes one object and test
        var obj1 = pool.take();
        assertNotNull(obj1);
        // takes second object and test
        var obj2 = pool.take();
        assertNotNull(obj2);
        // tries to take third object and test
        var obj3 = pool.tryTake();
        assertNull(obj3);

        pool.restore(obj1);
        pool.restore(obj2);

        // this pool doesn't provide any validation of the restored objects and allows
        // an object which is not taken from the pool to be restored to it,
        // even if the pool remainingCapacity() will increase above its maxSize() and createdTotal().
        pool.restore(new Object());

        assertEquals(3, pool.remainingCapacity());
        assertEquals(2, pool.createdTotal());
        assertEquals(2, pool.maxSize());
    }

    @Test
    public void testTimeWaited() {
        pool = new ConcurrentPool<>(new ConcurrentLinkedQueueCollection<>(), new SimpleObjectFactory(), 1, 1, true);

        long[] timeWaited = {-1};
        var obj1 = pool.take(timeWaited);
        assertNotNull(obj1);
        assertEquals(0L, timeWaited[0]);

        // pool is exhausted; timed tryTake must report positive waited time
        timeWaited[0] = -1;
        var obj2 = pool.tryTake(10, TimeUnit.MILLISECONDS, timeWaited);
        assertNull(obj2);
        assertTrue(timeWaited[0] > 0L);

        // zero-timeout tryTake when exhausted skips blocking and reports 0L
        timeWaited[0] = -1;
        assertNull(pool.tryTake(0, TimeUnit.MILLISECONDS, timeWaited));
        assertEquals(0L, timeWaited[0]);

        pool.restore(obj1);

        // uncontended tryTake and takeUninterruptibly report 0L
        timeWaited[0] = -1;
        obj1 = pool.tryTake(10, TimeUnit.MILLISECONDS, timeWaited);
        assertNotNull(obj1);
        assertEquals(0L, timeWaited[0]);
        pool.restore(obj1);

        // pre-interrupted takeUninterruptibly still acquires fairly and preserves interrupted flag
        Thread.currentThread().interrupt();
        try {
            timeWaited[0] = -1;
            obj1 = pool.takeUninterruptibly(timeWaited);
            assertNotNull(obj1);
            assertTrue(timeWaited[0] >= 0L);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // clear interrupted flag
        }
        pool.restore(obj1);
    }

    @Test
    public void testPrepareToTakePollsNextAvailableBeforeCreate() {
        var createdCount = new AtomicInteger(0);
        var destroyedCount = new AtomicInteger(0);
        Set<Object> invalidObjects = Collections.newSetFromMap(new IdentityHashMap<>());

        PoolObjectFactory<Object> factory = new PoolObjectFactory<>() {
            @Override
            public Object create() {
                createdCount.incrementAndGet();
                return new Object();
            }

            @Override
            public boolean readyToTake(Object obj) {
                return !invalidObjects.contains(obj);
            }

            @Override
            public boolean readyToRestore(Object obj) {
                return true;
            }

            @Override
            public void destroy(Object obj) {
                destroyedCount.incrementAndGet();
            }
        };

        pool = new ConcurrentPool<>(new ConcurrentLinkedDequeCollection<>(), factory, 3, 5, false);
        assertEquals(3, createdCount.get());

        // take all 3 initial objects, mark one invalid, restore it last so it sits at head of deque
        var o1 = pool.take();
        var o2 = pool.take();
        var o3 = pool.take();
        invalidObjects.add(o3);
        pool.restore(o1);
        pool.restore(o2);
        pool.restore(o3);

        // taking 1 object should destroy invalid o3 and return o2 from available without calling create()
        var taken = pool.take();
        assertSame(o2, taken);
        assertEquals(3, createdCount.get());
        assertEquals(1, destroyedCount.get());
        assertEquals(2, pool.createdTotal());
        assertEquals(1, pool.remainingCreated());
        assertEquals(1, pool.taken());

        // take remaining idle o1 plus 1 newly created object so we hold 3 objects, then restore & invalidate all 3:
        // prepareToTake caps extra polling to 1 additional object (2 validations total) before falling back to create()
        var o4 = pool.take(); // o1
        var o5 = pool.take(); // newly created (createdCount == 4)
        assertEquals(4, createdCount.get());
        invalidObjects.add(taken);
        invalidObjects.add(o4);
        invalidObjects.add(o5);
        pool.restore(taken); // o2 (tail)
        pool.restore(o4);    // middle
        pool.restore(o5);    // head
        assertEquals(3, pool.remainingCreated());

        var newlyCreated = pool.take();
        assertNotNull(newlyCreated);
        assertEquals(5, createdCount.get());
        assertEquals(3, destroyedCount.get()); // 1 earlier (o3) + 2 capped validations (o5 and o4), leaving o2 untouched
        assertEquals(2, pool.createdTotal());
        assertEquals(1, pool.remainingCreated());
        assertEquals(1, pool.taken());
        pool.restore(newlyCreated);
    }

    @Test
    public void testListenerOnRestoreRunsBeforeReadyToRestoreAndOnException() {
        var listenerRemovedBeforeFactory = new AtomicBoolean(false);
        var factory = new ExceptionThrowingObjectFactory();

        class TestTakenListener<T> extends TakenListener<T> {
            TestTakenListener(int cap) {
                super(cap);
            }

            T[] snapshot(T[] a) {
                return getTaken(a);
            }
        }

        final TestTakenListener<Object> listener = new TestTakenListener<>(5);
        PoolObjectFactory<Object> checkingFactory = new PoolObjectFactory<>() {
            @Override
            public Object create() {
                return factory.create();
            }

            @Override
            public boolean readyToTake(Object obj) {
                return factory.readyToTake(obj);
            }

            @Override
            public boolean readyToRestore(Object obj) {
                listenerRemovedBeforeFactory.set(listener.snapshot(new Object[0]).length == 0);
                return factory.readyToRestore(obj);
            }

            @Override
            public void destroy(Object obj) {
                factory.destroy(obj);
            }
        };

        pool = new ConcurrentPool<>(new ConcurrentLinkedDequeCollection<>(), checkingFactory, 1, 5, false, listener);

        var obj = pool.take();
        assertEquals(1, listener.snapshot(new Object[0]).length);

        factory.throwInReadyToRestore = true;
        assertThrows(RuntimeException.class, () -> pool.restore(obj));
        assertTrue(listenerRemovedBeforeFactory.get());
        assertEquals(0, listener.snapshot(new Object[0]).length);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testTakenListenerIdentitySemanticsWithEqualAndMutatedObjects() {
        class ExposedTakenListener<T> extends TakenListener<T> {
            ExposedTakenListener(int initialCapacity) {
                super(initialCapacity);
            }

            T[] snapshot(T[] a) {
                return getTaken(a);
            }
        }

        var listener = new ExposedTakenListener<List<String>>(2);
        PoolService<List<String>> listPool = new ConcurrentPool<>(
                new ConcurrentLinkedDequeCollection<>(),
                new PoolObjectFactory<>() {
                    @Override
                    public List<String> create() {
                        return new ArrayList<>();
                    }

                    @Override
                    public boolean readyToTake(List<String> obj) {
                        return true;
                    }

                    @Override
                    public boolean readyToRestore(List<String> obj) {
                        obj.clear();
                        return true;
                    }

                    @Override
                    public void destroy(List<String> obj) {
                    }
                },
                2, 2, false, listener);

        try {
            var list1 = listPool.take();
            var list2 = listPool.take();
            // list1 and list2 are distinct instances that are .equals() == true
            assertEquals(list1, list2);
            assertEquals(2, listener.snapshot(new List[0]).length);

            // mutate list1 while taken (changes list1.hashCode()) and restore it
            list1.add("mutated");
            listPool.restore(list1);

            var remaining = listener.snapshot(new List[0]);
            assertEquals(1, remaining.length);
            assertSame(list2, remaining[0]);

            listPool.restore(list2);
            assertEquals(0, listener.snapshot(new List[0]).length);
        } finally {
            listPool.terminate();
        }
    }
}
