package DTO;

import java.util.Objects;

/** A department and the ID of the faculty it belongs to. */
public final class DepartmentDTO {
    // Each object keeps its own values. The constructor assigns each field once.
    private final long id;
    private final String name;
    private final long facultyId;

    public DepartmentDTO(long id, String name, long facultyId) {
        this.id = id;
        this.name = name;
        this.facultyId = facultyId;
    }

    // These accessors keep the method names used by the model and JSP pages.
    public long id() {
        return id;
    }

    public String name() {
        return name;
    }

    public long facultyId() {
        return facultyId;
    }

    // Two DepartmentDTO objects are equal when all their field values match.
    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DepartmentDTO that)) {
            return false;
        }
        return id == that.id && Objects.equals(name, that.name) && facultyId == that.facultyId;
    }

    // Combine the same fields in declaration order so equal objects have equal hashes.
    @Override
    public int hashCode() {
        int result = Long.hashCode(id);
        result = 31 * result + Objects.hashCode(name);
        result = 31 * result + Long.hashCode(facultyId);
        return result;
    }

    // Keep the record's readable format when printing the object.
    @Override
    public String toString() {
        return "DepartmentDTO[id=" + id
                + ", name=" + name
                + ", facultyId=" + facultyId + "]";
    }
}
