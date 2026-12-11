package com.cs348.project;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "http://localhost:3000")
public class LabEquipmentController {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public static class UserPayload {
        private String name;
        private String email;
        private String role;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
    }

    public static class EquipmentPayload {
        private String name;
        private Integer categoryId;
        private String serialNumber;
        private Integer totalStock;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Integer getCategoryId() { return categoryId; }
        public void setCategoryId(Integer categoryId) { this.categoryId = categoryId; }
        public String getSerialNumber() { return serialNumber; }
        public void setSerialNumber(String serialNumber) { this.serialNumber = serialNumber; }
        public Integer getTotalStock() { return totalStock; }
        public void setTotalStock(Integer totalStock) { this.totalStock = totalStock; }
    }

    private static class InsufficientStockException extends RuntimeException {
        private InsufficientStockException(int equipmentId) {
            super("Insufficient available stock for equipment " + equipmentId);
        }
    }

    @jakarta.annotation.PostConstruct
    public void initDatabase() {
        // 1. Create tables
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS departments (" +
            "  id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "  name TEXT NOT NULL UNIQUE, " +
            "  building TEXT NOT NULL" +
            ");"
        );
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS categories (" +
            "  id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "  name TEXT NOT NULL UNIQUE, " +
            "  department_id INTEGER NOT NULL, " +
            "  FOREIGN KEY (department_id) REFERENCES departments(id) ON DELETE CASCADE" +
            ");"
        );
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS users (" +
            "  id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "  name TEXT NOT NULL, " +
            "  email TEXT NOT NULL UNIQUE, " +
            "  role TEXT NOT NULL CHECK(role IN ('STUDENT', 'RESEARCHER', 'FACULTY'))" +
            ");"
        );
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS equipment (" +
            "  id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "  name TEXT NOT NULL, " +
            "  category_id INTEGER NOT NULL, " +
            "  serial_number TEXT UNIQUE, " +
            "  total_stock INTEGER NOT NULL DEFAULT 1, " +
            "  available_stock INTEGER NOT NULL DEFAULT 0, " +
            "  FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE CASCADE" +
            ");"
        );
        boolean hasAvailableStock = jdbcTemplate.queryForList("PRAGMA table_info(equipment)").stream()
            .anyMatch(column -> "available_stock".equals(column.get("name")));
        if (!hasAvailableStock) {
            jdbcTemplate.execute(
                "ALTER TABLE equipment ADD COLUMN available_stock INTEGER NOT NULL DEFAULT 0"
            );
        }
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS reservations (" +
            "  id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "  user_id INTEGER NOT NULL, " +
            "  checkout_date DATE NOT NULL, " +
            "  return_date DATE NOT NULL, " +
            "  status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE', 'RETURNED', 'OVERDUE')), " +
            "  purpose TEXT, " +
            "  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT" +
            ");"
        );
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS reservation_items (" +
            "  reservation_id INTEGER NOT NULL, " +
            "  equipment_id INTEGER NOT NULL, " +
            "  quantity INTEGER NOT NULL CHECK(quantity > 0), " +
            "  PRIMARY KEY (reservation_id, equipment_id), " +
            "  FOREIGN KEY (reservation_id) REFERENCES reservations(id) ON DELETE CASCADE, " +
            "  FOREIGN KEY (equipment_id) REFERENCES equipment(id) ON DELETE RESTRICT" +
            ");"
        );
        jdbcTemplate.execute(
            "CREATE INDEX IF NOT EXISTS idx_reservations_checkout_date " +
            "ON reservations(checkout_date)"
        );
        jdbcTemplate.execute(
            "CREATE INDEX IF NOT EXISTS idx_reservations_user_checkout_date " +
            "ON reservations(user_id, checkout_date)"
        );
        jdbcTemplate.execute(
            "CREATE INDEX IF NOT EXISTS idx_equipment_category_id " +
            "ON equipment(category_id)"
        );
    }

    // --- Embedded Request DTO ---
    public static class ReservationPayload {
        private Integer userId;
        private String checkoutDate;
        private String returnDate;
        private String status;
        private String purpose;
        private List<ItemSelection> items;

        public static class ItemSelection {
            private Integer equipmentId;
            private Integer quantity;

            public Integer getEquipmentId() { return equipmentId; }
            public void setEquipmentId(Integer equipmentId) { this.equipmentId = equipmentId; }
            public Integer getQuantity() { return quantity; }
            public void setQuantity(Integer quantity) { this.quantity = quantity; }
        }

        public Integer getUserId() { return userId; }
        public void setUserId(Integer userId) { this.userId = userId; }
        public String getCheckoutDate() { return checkoutDate; }
        public void setCheckoutDate(String checkoutDate) { this.checkoutDate = checkoutDate; }
        public String getReturnDate() { return returnDate; }
        public void setReturnDate(String returnDate) { this.returnDate = returnDate; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getPurpose() { return purpose; }
        public void setPurpose(String purpose) { this.purpose = purpose; }
        public List<ItemSelection> getItems() { return items; }
        public void setItems(List<ItemSelection> items) { this.items = items; }
    }

    // --- Dynamic UI Lookups (Requirement 2c) ---

    @GetMapping("/users")
    public ResponseEntity<?> getUsers() {
        return ResponseEntity.ok(
            jdbcTemplate.queryForList("SELECT id, name, email, role FROM users ORDER BY name ASC")
        );
    }

    @PostMapping("/users")
    public ResponseEntity<?> createUser(@RequestBody UserPayload req) {
        if (req.getName() == null || req.getName().isBlank()
                || req.getEmail() == null || req.getEmail().isBlank()
                || req.getRole() == null
                || !List.of("STUDENT", "RESEARCHER", "FACULTY").contains(req.getRole())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Name, email, and a valid role are required"));
        }

        try {
            jdbcTemplate.update(
                "INSERT INTO users (name, email, role) VALUES (?, ?, ?)",
                req.getName().trim(), req.getEmail().trim(), req.getRole()
            );
        } catch (DataIntegrityViolationException ex) {
            return ResponseEntity.status(409).body(Map.of("error", "A user with that email already exists"));
        }

        return ResponseEntity.status(201).body(Map.of("message", "User created successfully"));
    }

    @GetMapping("/categories")
    public ResponseEntity<?> getCategories() {
        return ResponseEntity.ok(
            jdbcTemplate.queryForList("SELECT id, name FROM categories ORDER BY name ASC")
        );
    }

    @GetMapping("/equipment")
    public ResponseEntity<?> getEquipment() {
        return ResponseEntity.ok(
            jdbcTemplate.queryForList(
                "SELECT e.id, e.name, e.total_stock, e.available_stock, c.name AS category_name " +
                "FROM equipment e JOIN categories c ON e.category_id = c.id ORDER BY e.name ASC"
            )
        );
    }

    @PostMapping("/equipment")
    public ResponseEntity<?> createEquipment(@RequestBody EquipmentPayload req) {
        if (req.getName() == null || req.getName().isBlank()
                || req.getCategoryId() == null || req.getCategoryId() <= 0
                || req.getTotalStock() == null || req.getTotalStock() <= 0) {
            return ResponseEntity.badRequest().body(
                Map.of("error", "Name, category, and a positive stock quantity are required")
            );
        }

        Integer categoryCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM categories WHERE id = ?", Integer.class, req.getCategoryId()
        );
        if (categoryCount == null || categoryCount == 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a valid category"));
        }

        String serialNumber = req.getSerialNumber() == null || req.getSerialNumber().isBlank()
            ? null : req.getSerialNumber().trim();
        try {
            jdbcTemplate.update(
                "INSERT INTO equipment (name, category_id, serial_number, total_stock, available_stock) VALUES (?, ?, ?, ?, ?)",
                req.getName().trim(), req.getCategoryId(), serialNumber,
                req.getTotalStock(), req.getTotalStock()
            );
        } catch (DataIntegrityViolationException ex) {
            return ResponseEntity.status(409).body(Map.of("error", "That serial number is already in use"));
        }

        return ResponseEntity.status(201).body(Map.of("message", "Equipment created successfully"));
    }

    // --- CRUD Operations ---

    @GetMapping("/reservations")
    public ResponseEntity<?> getAllReservations() {
        String sql = 
            "SELECT r.id, r.checkout_date, r.return_date, r.status, r.purpose, " +
            "u.name AS user_name, u.id AS user_id, " +
            "COUNT(ri.equipment_id) AS total_equipment_types, " +
            "COALESCE(SUM(ri.quantity), 0) AS total_items " +
            "FROM reservations r " +
            "JOIN users u ON r.user_id = u.id " +
            "LEFT JOIN reservation_items ri ON r.id = ri.reservation_id " +
            "GROUP BY r.id ORDER BY r.id DESC";
        List<Map<String, Object>> reservations = jdbcTemplate.queryForList(sql);
        for (Map<String, Object> reservation : reservations) {
            reservation.put("items", jdbcTemplate.queryForList(
                "SELECT e.id AS equipment_id, e.name AS equipment_name, ri.quantity " +
                "FROM reservation_items ri JOIN equipment e ON ri.equipment_id = e.id " +
                "WHERE ri.reservation_id = ? ORDER BY e.name",
                reservation.get("id")
            ));
        }
        return ResponseEntity.ok(reservations);
    }

    @PostMapping("/reservations")
    @Transactional
    public ResponseEntity<?> createReservation(@RequestBody ReservationPayload req) {
        if (req.getUserId() == null || req.getCheckoutDate() == null || req.getReturnDate() == null
                || (req.getStatus() != null && !"ACTIVE".equals(req.getStatus()))
                || req.getItems() == null || req.getItems().isEmpty()) {
            return ResponseEntity.badRequest().body(
                Map.of("error", "A user, checkout date, return date, and at least one item are required")
            );
        }

        Map<Integer, Integer> requestedItems = new LinkedHashMap<>();
        for (ReservationPayload.ItemSelection item : req.getItems()) {
            if (item.getEquipmentId() == null || item.getQuantity() == null || item.getQuantity() <= 0) {
                return ResponseEntity.badRequest().body(
                    Map.of("error", "Each item must have an equipment ID and a positive quantity")
                );
            }
            requestedItems.merge(item.getEquipmentId(), item.getQuantity(), Integer::sum);
        }

        for (var item : requestedItems.entrySet()) {
            int updatedRows = jdbcTemplate.update(
                "UPDATE equipment SET available_stock = available_stock - ? " +
                "WHERE id = ? AND available_stock >= ?",
                item.getValue(), item.getKey(), item.getValue()
            );
            if (updatedRows == 0) {
                throw new InsufficientStockException(item.getKey());
            }
        }

        String insertReservationSql = 
            "INSERT INTO reservations (user_id, checkout_date, return_date, status, purpose) VALUES (?, ?, ?, ?, ?)";

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(insertReservationSql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, req.getUserId());
            ps.setString(2, req.getCheckoutDate());
            ps.setString(3, req.getReturnDate());
            ps.setString(4, req.getStatus() != null ? req.getStatus() : "ACTIVE");
            ps.setString(5, req.getPurpose());
            return ps;
        }, keyHolder);

        int newId = keyHolder.getKey().intValue();

        if (!requestedItems.isEmpty()) {
            String insertItemSql = "INSERT INTO reservation_items (reservation_id, equipment_id, quantity) VALUES (?, ?, ?)";
            for (var item : requestedItems.entrySet()) {
                jdbcTemplate.update(insertItemSql, newId, item.getKey(), item.getValue());
            }
        }
        return ResponseEntity.ok(Map.of("message", "Reservation created successfully", "id", newId));
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<?> handleInsufficientStock(InsufficientStockException ex) {
        return ResponseEntity.status(409).body(Map.of("error", ex.getMessage()));
    }

    @PutMapping("/reservations/{id}")
    @Transactional
    public ResponseEntity<?> updateReservation(@PathVariable int id, @RequestBody ReservationPayload req) {
        if (req.getStatus() != null
                && !List.of("ACTIVE", "RETURNED", "OVERDUE").contains(req.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a valid reservation status"));
        }

        List<Map<String, Object>> currentRows = jdbcTemplate.queryForList(
            "SELECT status, return_date, purpose FROM reservations WHERE id = ?", id
        );
        if (currentRows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Reservation not found"));
        }
        Map<String, Object> current = currentRows.get(0);
        String currentStatus = (String) current.get("status");
        if ("RETURNED".equals(currentStatus) && req.getStatus() == null) {
            return ResponseEntity.status(409).body(
                Map.of("error", "Returned reservations cannot be edited")
            );
        }
        if (req.getReturnDate() != null) {
            try {
                LocalDate returnDate = LocalDate.parse(req.getReturnDate());
                String checkoutDateValue = jdbcTemplate.queryForObject(
                    "SELECT checkout_date FROM reservations WHERE id = ?", String.class, id
                );
                LocalDate checkoutDate = LocalDate.parse(checkoutDateValue);
                if (returnDate.isBefore(checkoutDate)) {
                    return ResponseEntity.badRequest().body(
                        Map.of("error", "Return date cannot be before checkout date")
                    );
                }
            } catch (DateTimeParseException ex) {
                return ResponseEntity.badRequest().body(
                    Map.of("error", "Return date must use YYYY-MM-DD format")
                );
            }
        }
        String updatedStatus = req.getStatus() != null ? req.getStatus() : currentStatus;
        boolean currentlyCheckedOut = !"RETURNED".equals(currentStatus);
        boolean willBeCheckedOut = !"RETURNED".equals(updatedStatus);

        List<Map<String, Object>> items = jdbcTemplate.queryForList(
            "SELECT equipment_id, quantity FROM reservation_items WHERE reservation_id = ?", id
        );
        if (req.getItems() != null) {
            if (!currentlyCheckedOut) {
                return ResponseEntity.status(409).body(
                    Map.of("error", "Returned reservations cannot be edited")
                );
            }
            Map<Integer, Integer> requestedItems = new LinkedHashMap<>();
            for (ReservationPayload.ItemSelection item : req.getItems()) {
                if (item.getEquipmentId() == null || item.getQuantity() == null || item.getQuantity() <= 0
                        || requestedItems.put(item.getEquipmentId(), item.getQuantity()) != null) {
                    return ResponseEntity.badRequest().body(
                        Map.of("error", "Each existing item must have a unique equipment ID and a positive quantity")
                    );
                }
            }
            if (requestedItems.size() != items.size()
                    || items.stream().anyMatch(item ->
                        !requestedItems.containsKey(((Number) item.get("equipment_id")).intValue()))) {
                return ResponseEntity.badRequest().body(
                    Map.of("error", "Only quantities for existing equipment lines can be edited")
                );
            }

            for (Map<String, Object> item : items) {
                int equipmentId = ((Number) item.get("equipment_id")).intValue();
                int oldQuantity = ((Number) item.get("quantity")).intValue();
                int newQuantity = requestedItems.get(equipmentId);
                int difference = newQuantity - oldQuantity;
                if (difference > 0) {
                    int updatedRows = jdbcTemplate.update(
                        "UPDATE equipment SET available_stock = available_stock - ? " +
                        "WHERE id = ? AND available_stock >= ?",
                        difference, equipmentId, difference
                    );
                    if (updatedRows == 0) {
                        throw new InsufficientStockException(equipmentId);
                    }
                } else if (difference < 0) {
                    jdbcTemplate.update(
                        "UPDATE equipment SET available_stock = available_stock + ? WHERE id = ?",
                        -difference, equipmentId
                    );
                }
                if (difference != 0) {
                    jdbcTemplate.update(
                        "UPDATE reservation_items SET quantity = ? " +
                        "WHERE reservation_id = ? AND equipment_id = ?",
                        newQuantity, id, equipmentId
                    );
                    item.put("quantity", newQuantity);
                }
            }
        }

        if (currentlyCheckedOut && !willBeCheckedOut) {
            for (var item : items) {
                jdbcTemplate.update(
                    "UPDATE equipment SET available_stock = available_stock + ? WHERE id = ?",
                    item.get("quantity"), item.get("equipment_id")
                );
            }
        } else if (!currentlyCheckedOut && willBeCheckedOut) {
            for (var item : items) {
                int quantity = ((Number) item.get("quantity")).intValue();
                int equipmentId = ((Number) item.get("equipment_id")).intValue();
                int updatedRows = jdbcTemplate.update(
                    "UPDATE equipment SET available_stock = available_stock - ? " +
                    "WHERE id = ? AND available_stock >= ?",
                    quantity, equipmentId, quantity
                );
                if (updatedRows == 0) {
                    throw new InsufficientStockException(equipmentId);
                }
            }
        }

        String returnDate = req.getReturnDate() != null
            ? req.getReturnDate() : String.valueOf(current.get("return_date"));
        String purpose = req.getPurpose() != null
            ? req.getPurpose() : (String) current.get("purpose");
        String updateSql = "UPDATE reservations SET return_date = ?, status = ?, purpose = ? WHERE id = ?";
        jdbcTemplate.update(updateSql, returnDate, updatedStatus, purpose, id);
        return ResponseEntity.ok(Map.of("message", "Reservation updated successfully"));
    }

    @DeleteMapping("/reservations/{id}")
    @Transactional
    public ResponseEntity<?> deleteReservation(@PathVariable int id) {
        List<Map<String, Object>> reservationRows = jdbcTemplate.queryForList(
            "SELECT status FROM reservations WHERE id = ?", id
        );
        if (reservationRows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Reservation not found"));
        }
        String status = (String) reservationRows.get(0).get("status");
        if (!"RETURNED".equals(status)) {
            List<Map<String, Object>> items = jdbcTemplate.queryForList(
                "SELECT equipment_id, quantity FROM reservation_items WHERE reservation_id = ?", id
            );
            for (var item : items) {
                jdbcTemplate.update(
                    "UPDATE equipment SET available_stock = available_stock + ? WHERE id = ?",
                    item.get("quantity"), item.get("equipment_id")
                );
            }
        }
        jdbcTemplate.update("DELETE FROM reservation_items WHERE reservation_id = ?", id);
        int rows = jdbcTemplate.update("DELETE FROM reservations WHERE id = ?", id);
        if (rows > 0) {
            return ResponseEntity.ok(Map.of("message", "Reservation deleted"));
        }
        return ResponseEntity.status(404).body(Map.of("error", "Reservation not found"));
    }

    // --- Filtered Analytics Report ---

    @GetMapping("/reports/checkouts")
    public ResponseEntity<?> getCheckoutReport(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer userId) {

        StringBuilder query = new StringBuilder(
            "SELECT r.id, r.checkout_date, r.return_date, r.status, u.name AS user_name, " +
            "e.name AS equipment_name, c.name AS category_name, ri.quantity, " +
            "(julianday(r.return_date) - julianday(r.checkout_date)) AS duration_days " +
            "FROM reservations r " +
            "JOIN users u ON r.user_id = u.id " +
            "JOIN reservation_items ri ON r.id = ri.reservation_id " +
            "JOIN equipment e ON ri.equipment_id = e.id " +
            "JOIN categories c ON e.category_id = c.id " +
            "WHERE 1=1 "
        );

        var params = new ArrayList<Object>();

        if (startDate != null && !startDate.isBlank()) {
            query.append("AND r.checkout_date >= ? ");
            params.add(startDate);
        }
        if (endDate != null && !endDate.isBlank()) {
            query.append("AND r.checkout_date <= ? ");
            params.add(endDate);
        }
        if (categoryId != null && categoryId > 0) {
            query.append("AND c.id = ? ");
            params.add(categoryId);
        }
        if (userId != null && userId > 0) {
            query.append("AND r.user_id = ? ");
            params.add(userId);
        }

        query.append("ORDER BY r.checkout_date DESC");

        var records = jdbcTemplate.queryForList(query.toString(), params.toArray());

        int totalQuantity = 0;
        double totalDuration = 0;
        for (var row : records) {
            totalQuantity += ((Number) row.get("quantity")).intValue();
            totalDuration += ((Number) row.get("duration_days")).doubleValue();
        }

        double avgDuration = records.isEmpty() ? 0.0 : Math.round((totalDuration / records.size()) * 100.0) / 100.0;

        var response = new HashMap<String, Object>();
        response.put("records", records);
        response.put("totalRecords", records.size());
        response.put("totalItemsCheckedOut", totalQuantity);
        response.put("averageDurationDays", avgDuration);

        return ResponseEntity.ok(response);
    }
}