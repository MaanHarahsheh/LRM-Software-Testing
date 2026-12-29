package model;

import DTO.DepartmentDTO;
import DTO.FacultyDTO;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class Faculty {
    private Faculty() {}

    public static List<FacultyDTO> listAll() throws SQLException {
        // A new faculty must appear here even before its first department exists.
        String sql = """
                SELECT f.id, f.name, d.id AS department_id, d.name AS department_name
                FROM faculties f LEFT JOIN departments d ON d.faculty_id = f.id
                ORDER BY f.name, f.id, d.name
                """;
        List<FacultyDTO> faculties = new ArrayList<>();
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {
            FacultyDTO faculty = null;
            while (rows.next()) {
                long id = rows.getLong("id");
                if (faculty == null || faculty.id() != id) {
                    faculty = new FacultyDTO(id, rows.getString("name"), new ArrayList<>());
                    faculties.add(faculty);
                }
                long departmentId = rows.getLong("department_id");
                if (!rows.wasNull()) {
                    faculty.departments().add(new DepartmentDTO(departmentId, rows.getString("department_name"), id));
                }
            }
        }
        return faculties;
    }

    public static boolean create(String name) throws SQLException {
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement("INSERT INTO faculties (name) VALUES (?)")) {
            statement.setString(1, name);
            return statement.executeUpdate() == 1;
        }
    }

    public static boolean rename(long id, String name) throws SQLException {
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement("UPDATE faculties SET name = ? WHERE id = ?")) {
            statement.setString(1, name);
            statement.setLong(2, id);
            return statement.executeUpdate() == 1;
        }
    }

    public static boolean delete(long id) throws SQLException {
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement("DELETE FROM faculties WHERE id = ?")) {
            statement.setLong(1, id);
            return statement.executeUpdate() == 1;
        }
    }
}
