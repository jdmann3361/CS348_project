package com.cs348.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class ProjectApplicationTests {

	@Autowired
	private LabEquipmentController controller;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void contextLoads() {
	}

	@Test
	void sampleCategoriesAndEquipmentAreSeededIdempotently() {
		controller.initDatabase();
		controller.initDatabase();

		assertEquals(1, jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM categories WHERE name = 'Networking & Communication'",
			Integer.class
		));
		assertEquals(1, jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM categories WHERE name = 'Data Acquisition & Storage'",
			Integer.class
		));
		assertEquals(1, jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM equipment WHERE serial_number = 'NET-501'",
			Integer.class
		));
		assertEquals(1, jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM equipment WHERE serial_number = 'DAQ-601'",
			Integer.class
		));
		assertEquals(1, jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM reservations WHERE purpose = 'Campus Network Field Study'",
			Integer.class
		));
	}

	@Test
	void reportIndexesAreCreatedAndUsedForTheirFilters() {
		controller.initDatabase();

		assertIndexUsed(
			"SELECT id FROM reservations WHERE checkout_date >= ?",
			"idx_reservations_checkout_date", "2026-01-01"
		);
		assertIndexUsed(
			"SELECT id FROM reservations WHERE user_id = ? AND checkout_date >= ?",
			"idx_reservations_user_checkout_date", 1, "2026-01-01"
		);
		assertIndexUsed(
			"SELECT id FROM equipment WHERE category_id = ?",
			"idx_equipment_category_id", 1
		);
	}

	private void assertIndexUsed(String query, String expectedIndex, Object... parameters) {
		List<Map<String, Object>> plan = jdbcTemplate.queryForList(
			"EXPLAIN QUERY PLAN " + query, parameters
		);
		assertTrue(plan.stream().anyMatch(row -> row.values().stream()
			.anyMatch(value -> value != null && value.toString().contains(expectedIndex))));
	}

	@Test
	void checkoutReportCanBeFilteredByUser() {
		ResponseEntity<?> response = controller.getCheckoutReport(null, null, null, 1);
		Map<?, ?> report = assertInstanceOf(Map.class, response.getBody());
		List<?> records = assertInstanceOf(List.class, report.get("records"));

		assertFalse(records.isEmpty());
		int totalQuantity = 0;
		for (Object record : records) {
			Map<?, ?> row = assertInstanceOf(Map.class, record);
			assertEquals("Alice Smith", row.get("user_name"));
			totalQuantity += ((Number) row.get("quantity")).intValue();
		}
		assertEquals(records.size(), ((Number) report.get("totalRecords")).intValue());
		assertEquals(totalQuantity, ((Number) report.get("totalItemsCheckedOut")).intValue());

		ResponseEntity<?> unfilteredResponse = controller.getCheckoutReport(null, null, null, null);
		Map<?, ?> unfilteredReport = assertInstanceOf(Map.class, unfilteredResponse.getBody());
		List<?> unfilteredRecords = assertInstanceOf(List.class, unfilteredReport.get("records"));
		assertTrue(unfilteredRecords.size() >= records.size());
	}

	@Test
	void canCreateUserAndEquipment() {
		String suffix = UUID.randomUUID().toString();
		String email = "test-" + suffix + "@example.com";
		String serialNumber = "TEST-" + suffix;
		try {
			LabEquipmentController.UserPayload user = new LabEquipmentController.UserPayload();
			user.setName("Test User");
			user.setEmail(email);
			user.setRole("STUDENT");

			ResponseEntity<?> userResponse = controller.createUser(user);
			assertEquals(201, userResponse.getStatusCode().value());
			assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email
			));

			LabEquipmentController.EquipmentPayload equipment = new LabEquipmentController.EquipmentPayload();
			equipment.setName("Test Equipment");
			equipment.setCategoryId(1);
			equipment.setSerialNumber(serialNumber);
			equipment.setTotalStock(3);

			ResponseEntity<?> equipmentResponse = controller.createEquipment(equipment);
			assertEquals(201, equipmentResponse.getStatusCode().value());
			assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM equipment WHERE serial_number = ?", Integer.class, serialNumber
			));
			assertEquals(3, jdbcTemplate.queryForObject(
				"SELECT available_stock FROM equipment WHERE serial_number = ?", Integer.class, serialNumber
			));
		} finally {
			jdbcTemplate.update("DELETE FROM equipment WHERE serial_number = ?", serialNumber);
			jdbcTemplate.update("DELETE FROM users WHERE email = ?", email);
		}
	}

	@Test
	void checkoutConsumesStockAndRestockingFollowsReservationStatus() {
		String suffix = UUID.randomUUID().toString();
		String email = "stock-" + suffix + "@example.com";
		String serialOne = "STOCK-A-" + suffix;
		String serialTwo = "STOCK-B-" + suffix;
		int userId = 0;
		try {
			int testUserId = createTestUser(email);
			userId = testUserId;
			int equipmentId = createTestEquipment(serialOne, 5);
			int secondEquipmentId = createTestEquipment(serialTwo, 1);
			int reservationId = createTestReservation(testUserId, equipmentId, 3);
			assertAvailableStock(equipmentId, 2);

			assertThrows(RuntimeException.class, () -> createTestReservation(testUserId, equipmentId, 3));
			assertAvailableStock(equipmentId, 2);

			ResponseEntity<?> returned = controller.updateReservation(
				reservationId, reservationUpdate("RETURNED")
			);
			assertEquals(200, returned.getStatusCode().value());
			assertAvailableStock(equipmentId, 5);

			int otherReservationId = createTestReservation(testUserId, equipmentId, 4);
			assertAvailableStock(equipmentId, 1);
			assertThrows(RuntimeException.class, () -> controller.updateReservation(
				reservationId, reservationUpdate("ACTIVE")
			));
			assertAvailableStock(equipmentId, 1);

			controller.deleteReservation(reservationId);
			assertAvailableStock(equipmentId, 1);
			controller.deleteReservation(otherReservationId);
			assertAvailableStock(equipmentId, 5);

			assertThrows(RuntimeException.class, () -> createTestReservation(
				testUserId, List.of(new int[] { equipmentId, 2 }, new int[] { secondEquipmentId, 2 })
			));
			assertAvailableStock(equipmentId, 5);
			assertAvailableStock(secondEquipmentId, 1);
		} finally {
			if (userId != 0) {
				jdbcTemplate.update(
					"DELETE FROM reservation_items WHERE reservation_id IN " +
					"(SELECT id FROM reservations WHERE user_id = ?)", userId
				);
				jdbcTemplate.update("DELETE FROM reservations WHERE user_id = ?", userId);
				jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
			}
			jdbcTemplate.update(
				"DELETE FROM equipment WHERE serial_number IN (?, ?)", serialOne, serialTwo
			);
		}
	}

	@Test
	void activeReservationCanBeEditedWithoutExceedingStock() {
		String suffix = UUID.randomUUID().toString();
		String email = "edit-" + suffix + "@example.com";
		String serialNumber = "EDIT-" + suffix;
		int userId = 0;
		try {
			int testUserId = createTestUser(email);
			userId = testUserId;
			int equipmentId = createTestEquipment(serialNumber, 5);
			int reservationId = createTestReservation(testUserId, equipmentId, 2);

			LabEquipmentController.ReservationPayload edit = reservationEdit(
				"2026-11-25", "Updated purpose", equipmentId, 4
			);
			assertEquals(200, controller.updateReservation(reservationId, edit).getStatusCode().value());
			assertAvailableStock(equipmentId, 1);
			assertEquals(4, jdbcTemplate.queryForObject(
				"SELECT quantity FROM reservation_items WHERE reservation_id = ? AND equipment_id = ?",
				Integer.class, reservationId, equipmentId
			));
			assertEquals("2026-11-25", jdbcTemplate.queryForObject(
				"SELECT return_date FROM reservations WHERE id = ?", String.class, reservationId
			));
			assertEquals("Updated purpose", jdbcTemplate.queryForObject(
				"SELECT purpose FROM reservations WHERE id = ?", String.class, reservationId
			));
			LabEquipmentController.ReservationPayload invalidDate = reservationEdit(
				"2026-11-09", "Invalid date", equipmentId, 4
			);
			assertEquals(400, controller.updateReservation(reservationId, invalidDate).getStatusCode().value());
			assertAvailableStock(equipmentId, 1);

			LabEquipmentController.ReservationPayload reduce = reservationEdit(
				"2026-11-26", "Reduced quantity", equipmentId, 1
			);
			assertEquals(200, controller.updateReservation(reservationId, reduce).getStatusCode().value());
			assertAvailableStock(equipmentId, 4);

			LabEquipmentController.ReservationPayload tooMany = reservationEdit(
				"2026-11-27", "Should roll back", equipmentId, 6
			);
			assertThrows(RuntimeException.class, () -> controller.updateReservation(reservationId, tooMany));
			assertAvailableStock(equipmentId, 4);
			assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT quantity FROM reservation_items WHERE reservation_id = ? AND equipment_id = ?",
				Integer.class, reservationId, equipmentId
			));

			List<?> reservations = assertInstanceOf(
				List.class, controller.getAllReservations().getBody()
			);
			Map<?, ?> listedReservation = reservations.stream()
				.map(row -> assertInstanceOf(Map.class, row))
				.filter(row -> ((Number) row.get("id")).intValue() == reservationId)
				.findFirst()
				.orElseThrow();
			List<?> listedItems = assertInstanceOf(List.class, listedReservation.get("items"));
			Map<?, ?> listedItem = assertInstanceOf(Map.class, listedItems.get(0));
			assertEquals("Stock Test Equipment", listedItem.get("equipment_name"));
			assertEquals(1, ((Number) listedItem.get("quantity")).intValue());

			LabEquipmentController.ReservationPayload returnedUpdate = reservationUpdate("RETURNED");
			returnedUpdate.setReturnDate("2026-11-27");
			controller.updateReservation(reservationId, returnedUpdate);
			LabEquipmentController.ReservationPayload returnedEdit = reservationEdit(
				"2026-11-28", "Not allowed", equipmentId, 2
			);
			ResponseEntity<?> rejected = controller.updateReservation(reservationId, returnedEdit);
			assertEquals(409, rejected.getStatusCode().value());
			LabEquipmentController.ReservationPayload returnedFieldsOnly =
				new LabEquipmentController.ReservationPayload();
			returnedFieldsOnly.setReturnDate("2026-11-29");
			returnedFieldsOnly.setPurpose("Also not allowed");
			assertEquals(409, controller.updateReservation(
				reservationId, returnedFieldsOnly
			).getStatusCode().value());
			assertEquals("2026-11-27", jdbcTemplate.queryForObject(
				"SELECT return_date FROM reservations WHERE id = ?", String.class, reservationId
			));
			assertAvailableStock(equipmentId, 5);
		} finally {
			if (userId != 0) {
				jdbcTemplate.update(
					"DELETE FROM reservation_items WHERE reservation_id IN " +
					"(SELECT id FROM reservations WHERE user_id = ?)", userId
				);
				jdbcTemplate.update("DELETE FROM reservations WHERE user_id = ?", userId);
				jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
			}
			jdbcTemplate.update("DELETE FROM equipment WHERE serial_number = ?", serialNumber);
		}
	}

	private int createTestUser(String email) {
		jdbcTemplate.update(
			"INSERT INTO users (name, email, role) VALUES (?, ?, ?)",
			"Stock Test User", email, "STUDENT"
		);
		return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Integer.class, email);
	}

	private int createTestEquipment(String serialNumber, int stock) {
		LabEquipmentController.EquipmentPayload equipment = new LabEquipmentController.EquipmentPayload();
		equipment.setName("Stock Test Equipment");
		equipment.setCategoryId(1);
		equipment.setSerialNumber(serialNumber);
		equipment.setTotalStock(stock);
		assertEquals(201, controller.createEquipment(equipment).getStatusCode().value());
		return jdbcTemplate.queryForObject(
			"SELECT id FROM equipment WHERE serial_number = ?", Integer.class, serialNumber
		);
	}

	private int createTestReservation(int userId, int equipmentId, int quantity) {
		return createTestReservation(userId, List.of(new int[] { equipmentId, quantity }));
	}

	private int createTestReservation(int userId, List<int[]> items) {
		LabEquipmentController.ReservationPayload reservation =
			new LabEquipmentController.ReservationPayload();
		reservation.setUserId(userId);
		reservation.setCheckoutDate("2026-11-10");
		reservation.setReturnDate("2026-11-17");
		reservation.setStatus("ACTIVE");
		reservation.setPurpose("Stock test");
		reservation.setItems(items.stream().map(item -> {
			LabEquipmentController.ReservationPayload.ItemSelection selection =
				new LabEquipmentController.ReservationPayload.ItemSelection();
			selection.setEquipmentId(item[0]);
			selection.setQuantity(item[1]);
			return selection;
		}).toList());
		ResponseEntity<?> response = controller.createReservation(reservation);
		Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
		return ((Number) body.get("id")).intValue();
	}

	private LabEquipmentController.ReservationPayload reservationUpdate(String status) {
		LabEquipmentController.ReservationPayload reservation =
			new LabEquipmentController.ReservationPayload();
		reservation.setReturnDate("2026-11-20");
		reservation.setStatus(status);
		reservation.setPurpose("Stock test");
		return reservation;
	}

	private LabEquipmentController.ReservationPayload reservationEdit(
			String returnDate, String purpose, int equipmentId, int quantity) {
		LabEquipmentController.ReservationPayload reservation =
			new LabEquipmentController.ReservationPayload();
		reservation.setReturnDate(returnDate);
		reservation.setPurpose(purpose);
		LabEquipmentController.ReservationPayload.ItemSelection item =
			new LabEquipmentController.ReservationPayload.ItemSelection();
		item.setEquipmentId(equipmentId);
		item.setQuantity(quantity);
		reservation.setItems(List.of(item));
		return reservation;
	}

	private void assertAvailableStock(int equipmentId, int expectedStock) {
		assertEquals(expectedStock, jdbcTemplate.queryForObject(
			"SELECT available_stock FROM equipment WHERE id = ?", Integer.class, equipmentId
		));
	}
}
