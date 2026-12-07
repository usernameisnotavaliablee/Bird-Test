package qx.mita;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;

/** Breadth-first search over course memberships authorized for the current viewer. */
public final class CourseNetwork {
    public static final int ALL_DEPTHS = Integer.MAX_VALUE;
    private static final int BATCH_ROWS = 96;
    private static final int BATCH_WORK = 1024;

    public static final class Person {
        public final String id;
        public final String name;

        public Person(String id, String name) {
            this.id = Objects.requireNonNull(id);
            this.name = Objects.requireNonNull(name);
        }
    }

    public static final class Connection {
        public final Person person;
        public final Person via;
        public final int depth;

        private Connection(Person person, Person via, int depth) {
            this.person = person;
            this.via = via;
            this.depth = depth;
        }
    }

    /** Local visual self-check only: rows built without running a traversal. */
    public static Connection synthetic(Person person, Person via, int depth) {
        return new Connection(person, via, depth);
    }

    public static final class Batch {
        public final List<Connection> rows;
        /** Depth of the next pending course, or zero after traversal ends. */
        public final int nextDepth;

        private Batch(List<Connection> rows, int nextDepth) {
            this.rows = Collections.unmodifiableList(rows);
            this.nextDepth = nextDepth;
        }
    }

    private static final class Course {
        final Iterator<Person> members;
        final Person via;
        final int depth;

        Course(List<Person> members, Person via, int depth) {
            this.members = members.iterator();
            this.via = via;
            this.depth = depth;
        }
    }

    private final Map<String, List<Person>> pendingCourses = new HashMap<>();
    private final Map<String, List<String>> coursesByPerson = new HashMap<>();
    private final Set<String> seenPeople = new HashSet<>();
    private final ArrayDeque<Course> queue = new ArrayDeque<>();
    private Iterator<String> courseLinks = Collections.<String>emptyList().iterator();
    private Person courseOwner;

    /**
     * Use from a single worker thread. The course IDs are scoped to the viewer's
     * school and term. Membership lists belong to an immutable authorized snapshot.
     */
    public CourseNetwork(String selfId, Collection<String> ownCourseIds,
                         Map<String, ? extends List<Person>> sharedByCourse) {
        seenPeople.add(Objects.requireNonNull(selfId));
        for (Map.Entry<String, ? extends List<Person>> entry : sharedByCourse.entrySet()) {
            checkCancelled();
            String courseId = entry.getKey();
            List<Person> members = entry.getValue();
            pendingCourses.put(courseId, members);
            for (Person member : members) {
                checkCancelled();
                if (!selfId.equals(member.id)) {
                    List<String> links = coursesByPerson.get(member.id);
                    if (links == null) {
                        links = new ArrayList<>();
                        coursesByPerson.put(member.id, links);
                    }
                    links.add(courseId);
                }
            }
        }
        for (String courseId : ownCourseIds) {
            checkCancelled();
            enqueue(courseId, null, 1);
        }
    }

    public Batch advance(int depth) {
        if (depth < 1) {
            throw new IllegalArgumentException("Depth must be at least 1");
        }
        List<Connection> rows = new ArrayList<>();
        int work = 0;
        while (!queue.isEmpty() && work < BATCH_WORK && rows.size() < BATCH_ROWS) {
            checkCancelled();
            Course course = queue.peek();
            if (course.depth > depth) {
                break;
            }
            work++;
            if (courseLinks.hasNext()) {
                enqueue(courseLinks.next(), courseOwner, course.depth + 1);
                continue;
            }
            courseOwner = null;
            if (!course.members.hasNext()) {
                queue.remove();
                continue;
            }
            Person member = course.members.next();
            if (seenPeople.add(member.id)) {
                rows.add(new Connection(member, course.via, course.depth));
                courseLinks = coursesByPerson.remove(member.id).iterator();
                courseOwner = member;
            }
        }
        return new Batch(rows, queue.isEmpty() ? 0 : queue.peek().depth);
    }

    private void enqueue(String courseId, Person via, int depth) {
        List<Person> members = pendingCourses.remove(courseId);
        if (members != null && !members.isEmpty()) {
            queue.add(new Course(members, via, depth));
        }
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException();
        }
    }
}
