package DTO;

import java.util.List;
import java.util.Objects;

/** A faculty and the departments displayed under it. */
public final class FacultyDTO {
    // Each object keeps its own values. The constructor assigns each field once.
    private final long id;
    private final String name;
    private final List<DepartmentDTO> departments;

    public FacultyDTO(long id, String name, List<DepartmentDTO> departments) {
        this.id = id;
        this.name = name;
        this.departments = departments;
    }

    // These accessors keep the method names used by the model and JSP pages.
    public long id() {
        return id;
    }

    public String name() {
        return name;
    }

    // Faculty.listAll() adds departments to this same list as it reads database rows.
    public List<DepartmentDTO> departments() {
        return departments;
    }

    // Two FacultyDTO objects are equal when all their field values match.
    @Override
    public boolean equals(Object other) {
        if (!(other instanceof FacultyDTO that)) {
            return false;
        }
        return id == that.id
                && Objects.equals(name, that.name)
                && Objects.equals(departments, that.departments);
    }

    // Combine the same fields in declaration order so equal objects have equal hashes.
    @Override
    public int hashCode() {
        int result = Long.hashCode(id);
        result = 31 * result + Objects.hashCode(name);
        result = 31 * result + Objects.hashCode(departments);
        return result;
    }

    // Keep the record's readable format when printing the object.
    @Override
    public String toString() {
        return "FacultyDTO[id=" + id
                + ", name=" + name
                + ", departments=" + departments + "]";
    }
}
