package qx.mita;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;

public final class CourseNetworkSmoke {
    public static void main(String[] args) {
        shortestPathsAndDepthLimits();
        denseCourseYields();
        unlimitedDepthTerminates();
        cancellationStopsTraversal();
        System.out.println("CourseNetwork smoke checks passed");
    }

    private static void shortestPathsAndDepthLimits() {
        CourseNetwork.Person self = person("self");
        CourseNetwork.Person a = person("a");
        CourseNetwork.Person b = person("b");
        CourseNetwork.Person c = person("c");
        CourseNetwork.Person d = person("d");
        CourseNetwork.Person e = person("e");
        CourseNetwork.Person hidden = person("hidden");

        Map<String, List<CourseNetwork.Person>> courses = new HashMap<>();
        courses.put("own-1", Arrays.asList(self, a, b, a));
        courses.put("own-2", Arrays.asList(b, c));
        courses.put("shared-1", Arrays.asList(a, c, d));
        courses.put("shared-2", Arrays.asList(c, d));
        courses.put("shared-3", Arrays.asList(d, e, a));
        courses.put("disconnected", Arrays.asList(self, hidden));

        CourseNetwork network = new CourseNetwork(self.id,
                Arrays.asList("own-1", "own-2", "own-1", "absent"), courses);
        CourseNetwork.Batch one = network.advance(1);
        check(one.rows.size() == 3 && one.nextDepth == 2, "one layer only");
        row(one.rows.get(0), a, null, 1);
        row(one.rows.get(1), b, null, 1);
        row(one.rows.get(2), c, null, 1);

        CourseNetwork.Batch hold = network.advance(1);
        check(hold.rows.isEmpty() && hold.nextDepth == 2, "depth guard");
        CourseNetwork.Batch two = network.advance(2);
        check(two.rows.size() == 2 && two.nextDepth == 0, "dedup and exhaustion");
        row(two.rows.get(0), d, a, 2);
        row(two.rows.get(1), e, a, 2);

        CourseNetwork empty = new CourseNetwork(self.id, Collections.emptyList(), courses);
        CourseNetwork.Batch result = empty.advance(CourseNetwork.ALL_DEPTHS);
        check(result.rows.isEmpty() && result.nextDepth == 0, "no own course seeds");
    }

    private static void denseCourseYields() {
        CourseNetwork.Person a = person("a");
        List<CourseNetwork.Person> repeated = new ArrayList<>(Collections.nCopies(5000, a));
        CourseNetwork.Person last = person("last");
        repeated.add(last);
        CourseNetwork network = new CourseNetwork("self", Collections.singletonList("own"),
                Collections.singletonMap("own", repeated));
        CourseNetwork.Batch first = network.advance(1);
        check(first.rows.size() == 1 && first.nextDepth == 1, "yield even when rows dedup");
        row(first.rows.get(0), a, null, 1);
        int batches = 1;
        int discovered = 1;
        for (CourseNetwork.Batch batch = first; batch.nextDepth != 0; ) {
            batch = network.advance(1);
            discovered += batch.rows.size();
            batches++;
            check(batches < 20, "dense course terminates");
            for (CourseNetwork.Connection connection : batch.rows) {
                row(connection, last, null, 1);
            }
        }
        check(batches > 1 && discovered == 2, "dense course deduplicates");
    }

    private static void unlimitedDepthTerminates() {
        CourseNetwork.Person self = person("self");
        CourseNetwork.Person previous = self;
        Map<String, List<CourseNetwork.Person>> courses = new HashMap<>();
        for (int step = 1; step <= 512; step++) {
            CourseNetwork.Person next = person("p" + step);
            courses.put("course-" + step, Arrays.asList(previous, next));
            previous = next;
        }
        courses.put("last-duplicate", Arrays.asList(previous, previous));
        CourseNetwork network = new CourseNetwork(self.id, Collections.singletonList("course-1"), courses);
        int found = 0;
        int batches = 0;
        CourseNetwork.Batch batch;
        do {
            batch = network.advance(CourseNetwork.ALL_DEPTHS);
            for (CourseNetwork.Connection connection : batch.rows) {
                found++;
                check(connection.depth == found && connection.person.id.equals("p" + found),
                        "exact distance along the chain");
                check(found == 1 ? connection.via == null : connection.via.id.equals("p" + (found - 1)),
                        "previous layer provenance");
            }
            check(++batches < 20, "unlimited traversal terminates");
        } while (batch.nextDepth != 0);
        check(found == 512 && batches > 1, "all layers processed in batches");
    }

    private static void cancellationStopsTraversal() {
        CourseNetwork network = new CourseNetwork("self", Collections.singletonList("own"),
                Collections.singletonMap("own", Collections.singletonList(person("a"))));
        Thread.currentThread().interrupt();
        try {
            network.advance(CourseNetwork.ALL_DEPTHS);
            throw new AssertionError("expected cancellation");
        } catch (CancellationException expected) {
            // Closing the view interrupts its worker.
        } finally {
            Thread.interrupted();
        }
        check(network.advance(1).rows.size() == 1, "cancellation leaves traversal consistent");
    }

    private static CourseNetwork.Person person(String id) {
        return new CourseNetwork.Person(id, id);
    }

    private static void row(CourseNetwork.Connection entry, CourseNetwork.Person person,
                            CourseNetwork.Person via, int depth) {
        check(entry.person == person && entry.via == via && entry.depth == depth,
                "unexpected connection " + entry.person.id);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
