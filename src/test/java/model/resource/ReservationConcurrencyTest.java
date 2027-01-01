/*
 * Omar - R13
 * Uses independent MySQL connections to check concurrent bookings
 * and approvals. Covers lock release after commit or rollback,
 * overlapping requests, adjacent slots and different resources.
 */
package model.resource;

import static org.junit.Assert.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import model.DatabaseConnection;
import model.User.Account;
import model.resource.ReservationTestSupport.Fixture;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/** R13: Concurrency control using two independent real MySQL connections. */
public class ReservationConcurrencyTest {
    private static Fixture fix;
    private static LocalDate day;

    @BeforeClass
    public static void setupFixture() throws Exception {
        fix = Fixture.create();
        day = LocalDate.now().plusDays(7);
    }

    @AfterClass
    public static void cleanupFixture() {
        if (fix != null) fix.cleanup();
    }

    @Before
    public void resetBookings() throws Exception {
        fix.clearBookings();
    }

    private static long connectionId(Connection c) throws SQLException {
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT CONNECTION_ID()")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private int[] raceRequests(Account a1, long res1, LocalTime s1, LocalTime e1,
                               Account a2, long res2, LocalTime s2, LocalTime e2,
                               AtomicLong cid1, AtomicLong cid2) throws Exception {
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        AtomicInteger otherErr = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> f1 = pool.submit(() -> runRequest(a1, res1, s1, e1, "t1", cid1, ready, go, ok, conflict, otherErr));
            Future<?> f2 = pool.submit(() -> runRequest(a2, res2, s2, e2, "t2", cid2, ready, go, ok, conflict, otherErr));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        return new int[] { ok.get(), conflict.get(), otherErr.get() };
    }

    private void runRequest(Account actor, long resourceId, LocalTime start, LocalTime end, String note,
                            AtomicLong cid, CountDownLatch ready, CountDownLatch go,
                            AtomicInteger ok, AtomicInteger conflict, AtomicInteger otherErr) {
        try (Connection c = DatabaseConnection.getConnection()) {
            cid.set(connectionId(c));
            c.setAutoCommit(false);
            ready.countDown();
            go.await();
            try {
                new Reservations(c, actor).request(resourceId, day, start, end, "ACADEMIC", note);
                c.commit();
                ok.incrementAndGet();
            } catch (IllegalArgumentException ex) {
                c.rollback();
                conflict.incrementAndGet();
            } catch (Exception ex) {
                c.rollback();
                otherErr.incrementAndGet();
                System.err.println("Unexpected race error (" + note + "): " + ex);
            }
        } catch (Exception ex) {
            otherErr.incrementAndGet();
            System.err.println("Connection error (" + note + "): " + ex);
        }
    }

    @Test(timeout = 20000) // R13-EP-01 / ST-01
    public void rc01_sameSlotRace_exactlyOneWins() throws Exception {
        AtomicLong cid1 = new AtomicLong(), cid2 = new AtomicLong();
        int[] r = raceRequests(fix.student1, fix.resA, LocalTime.of(10, 0), LocalTime.of(11, 0),
                fix.student2, fix.resA, LocalTime.of(10, 0), LocalTime.of(11, 0), cid1, cid2);
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R13-RC-01] cidDiff=%b ok=%d conf=%d err=%d r=%d h=%d%n",
                    cid1.get() != cid2.get(), r[0], r[1], r[2], rr, hr);
            assertNotEquals(cid1.get(), cid2.get());
            assertEquals(1, r[0]);
            assertEquals(1, r[1]);
            assertEquals(0, r[2]);
            assertEquals(1, rr);
            assertEquals(1, hr);
        }
    }

    @Test(timeout = 20000) // R13-EP-02 / BR-01
    public void rc02_partialOverlapRace_exactlyOneWins() throws Exception {
        AtomicLong cid1 = new AtomicLong(), cid2 = new AtomicLong();
        int[] r = raceRequests(fix.student1, fix.resA, LocalTime.of(10, 0), LocalTime.of(11, 0),
                fix.student2, fix.resA, LocalTime.of(10, 30), LocalTime.of(11, 30), cid1, cid2);
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R13-RC-02] cidDiff=%b ok=%d conf=%d err=%d r=%d h=%d%n",
                    cid1.get() != cid2.get(), r[0], r[1], r[2], rr, hr);
            assertNotEquals(cid1.get(), cid2.get());
            assertEquals(1, r[0]);
            assertEquals(1, r[1]);
            assertEquals(0, r[2]);
            assertEquals(1, rr);
            assertEquals(1, hr);
        }
    }

    @Test(timeout = 20000) // R13-EP-03 / ST-02 (lock held until commit)
    public void rc03_lockWaitsUntilCommitThenRejects() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        AtomicLong cid2 = new AtomicLong();
        try (Connection c1 = DatabaseConnection.getConnection()) {
            long cid1 = connectionId(c1);
            c1.setAutoCommit(false);
            new Reservations(c1, fix.student1).request(
                    fix.resA, day, LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "holder");

            Future<String> f2 = pool.submit(() -> {
                try (Connection c2 = DatabaseConnection.getConnection()) {
                    cid2.set(connectionId(c2));
                    c2.setAutoCommit(false);
                    try {
                        new Reservations(c2, fix.student2).request(
                                fix.resA, day, LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "waiter");
                        c2.commit();
                        return "BOOKED";
                    } catch (IllegalArgumentException ex) {
                        c2.rollback();
                        return "CONFLICT";
                    }
                }
            });

            Thread.sleep(400);
            boolean waitedOnLock = !f2.isDone();
            c1.commit();
            String result2 = f2.get(10, TimeUnit.SECONDS);

            try (Connection v = DatabaseConnection.getConnection()) {
                int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
                int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
                System.out.printf("[R13-RC-03] cidDiff=%b waited=%b c2=%s r=%d h=%d%n",
                        cid1 != cid2.get(), waitedOnLock, result2, rr, hr);
                assertNotEquals(cid1, cid2.get());
                assertTrue(waitedOnLock);
                assertEquals("CONFLICT", result2);
                assertEquals(1, rr);
                assertEquals(1, hr);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test(timeout = 20000) // R13-EP-04 / BR-02 (lock held until rollback)
    public void rc04_lockWaitsUntilRollbackThenSucceeds() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        AtomicLong cid2 = new AtomicLong();
        try (Connection c1 = DatabaseConnection.getConnection()) {
            long cid1 = connectionId(c1);
            c1.setAutoCommit(false);
            new Reservations(c1, fix.student1).request(
                    fix.resA, day, LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "holder");

            Future<String> f2 = pool.submit(() -> {
                try (Connection c2 = DatabaseConnection.getConnection()) {
                    cid2.set(connectionId(c2));
                    c2.setAutoCommit(false);
                    try {
                        new Reservations(c2, fix.student2).request(
                                fix.resA, day, LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "waiter");
                        c2.commit();
                        return "BOOKED";
                    } catch (IllegalArgumentException ex) {
                        c2.rollback();
                        return "CONFLICT";
                    }
                }
            });

            Thread.sleep(400);
            boolean waitedOnLock = !f2.isDone();
            c1.rollback();
            String result2 = f2.get(10, TimeUnit.SECONDS);

            try (Connection v = DatabaseConnection.getConnection()) {
                int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
                int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
                long owner = -1;
                try (PreparedStatement ps = v.prepareStatement(
                        "SELECT user_id FROM reservations WHERE resource_id=?")) {
                    ps.setLong(1, fix.resA);
                    try (ResultSet rs = ps.executeQuery()) { if (rs.next()) owner = rs.getLong(1); }
                }
                System.out.printf("[R13-RC-04] cidDiff=%b waited=%b c2=%s ownerIsS2=%b r=%d h=%d%n",
                        cid1 != cid2.get(), waitedOnLock, result2, owner == fix.student2.id(), rr, hr);
                assertNotEquals(cid1, cid2.get());
                assertTrue(waitedOnLock);
                assertEquals("BOOKED", result2);
                assertEquals(fix.student2.id(), owner);
                assertEquals(1, rr);
                assertEquals(1, hr);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test(timeout = 20000) // R13-BVA-01 (back-to-back concurrent bookings)
    public void rc05_backToBackConcurrent_bothSucceed() throws Exception {
        AtomicLong cid1 = new AtomicLong(), cid2 = new AtomicLong();
        int[] r = raceRequests(fix.student1, fix.resA, LocalTime.of(10, 0), LocalTime.of(11, 0),
                fix.student2, fix.resA, LocalTime.of(11, 0), LocalTime.of(12, 0), cid1, cid2);
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R13-RC-05] cidDiff=%b ok=%d conf=%d err=%d r=%d h=%d%n",
                    cid1.get() != cid2.get(), r[0], r[1], r[2], rr, hr);
            assertNotEquals(cid1.get(), cid2.get());
            assertEquals(2, r[0]);
            assertEquals(0, r[1]);
            assertEquals(0, r[2]);
            assertEquals(2, rr);
            assertEquals(2, hr);
        }
    }

    @Test(timeout = 20000) // R13-EP-05 / BR-03 (two managers approve overlapping PENDING rows)
    public void rc06_concurrentApproveOverlapping_onlyOneApproved() throws Exception {
        long id1 = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(12, 0), "ACADEMIC", "PENDING_APPROVAL");
        long id2 = fix.insertReservation(fix.student2.id(), fix.resA, day,
                LocalTime.of(11, 0), LocalTime.of(13, 0), "ACADEMIC", "PENDING_APPROVAL");

        AtomicInteger ok = new AtomicInteger(), conflict = new AtomicInteger(), err = new AtomicInteger();
        AtomicLong cid1 = new AtomicLong(), cid2 = new AtomicLong();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> f1 = pool.submit(() -> runApprove(fix.labAdminA, id1, cid1, ready, go, ok, conflict, err));
            Future<?> f2 = pool.submit(() -> runApprove(fix.sysAdmin, id2, cid2, ready, go, ok, conflict, err));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        try (Connection v = DatabaseConnection.getConnection()) {
            int approved = countByStatus(v, fix.resA, "APPROVED");
            int pending = countByStatus(v, fix.resA, "PENDING_APPROVAL");
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R13-RC-06] cidDiff=%b ok=%d conf=%d err=%d app=%d pend=%d h=%d%n",
                    cid1.get() != cid2.get(), ok.get(), conflict.get(), err.get(), approved, pending, hr);
            assertNotEquals(cid1.get(), cid2.get());
            assertEquals(1, ok.get());
            assertEquals(1, conflict.get());
            assertEquals(0, err.get());
            assertEquals(1, approved);
            assertEquals(1, pending);
            assertEquals(1, hr);
        }
    }

    private void runApprove(Account actor, long resRowId, AtomicLong cid,
                            CountDownLatch ready, CountDownLatch go,
                            AtomicInteger ok, AtomicInteger conflict, AtomicInteger err) {
        try (Connection c = DatabaseConnection.getConnection()) {
            cid.set(connectionId(c));
            c.setAutoCommit(false);
            ready.countDown();
            go.await();
            try {
                new Reservations(c, actor).change(fix.resA, resRowId, "approve", "");
                c.commit();
                ok.incrementAndGet();
            } catch (IllegalArgumentException ex) {
            c.rollback();
            System.out.println("  [rc06-reject] " + actor.role() + ": " + ex.getMessage());
            conflict.incrementAndGet();
            } catch (Exception ex) {
                c.rollback();
                err.incrementAndGet();
            }
        } catch (Exception ex) {
            err.incrementAndGet();
        }
    }

    @Test // R13-EP-06 (lock guard rejects autoCommit=true)
    public void rc07_autoCommitRejectedByLock() throws Exception {
        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(true);
            try {
                Catalog.lock(c, fix.resA);
                fail("Expected IllegalStateException when autoCommit is true");
            } catch (IllegalStateException ex) {
                System.out.printf("[R13-RC-07] err=%s%n", ex.getMessage());
                assertEquals("Start a transaction first.", ex.getMessage());
            }
        }
    }

    @Test(timeout = 20000) // R13-EP-07 (different resources concurrently)
    public void rc08_differentResourcesConcurrent_bothSucceed() throws Exception {
        AtomicLong cid1 = new AtomicLong(), cid2 = new AtomicLong();
        int[] r = raceRequests(fix.student1, fix.resA, LocalTime.of(10, 0), LocalTime.of(11, 0),
                fix.student2, fix.resSecondA, LocalTime.of(10, 0), LocalTime.of(11, 0), cid1, cid2);
        try (Connection v = DatabaseConnection.getConnection()) {
            int r1 = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int r2 = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resSecondA);
            System.out.printf("[R13-RC-08] cidDiff=%b ok=%d conf=%d err=%d r1=%d r2=%d%n",
                    cid1.get() != cid2.get(), r[0], r[1], r[2], r1, r2);
            assertNotEquals(cid1.get(), cid2.get());
            assertEquals(2, r[0]);
            assertEquals(0, r[1]);
            assertEquals(0, r[2]);
            assertEquals(1, r1);
            assertEquals(1, r2);
        }
    }

    private static int countByStatus(Connection c, long resourceId, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM reservations WHERE resource_id=? AND status=?")) {
            ps.setLong(1, resourceId);
            ps.setString(2, status);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}