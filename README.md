# Lab Equipment Checkout Design

## Project overview

This project is a full-stack lab equipment checkout system for managing equipment across university departments and categories. It provides a React interface and a Spring Boot REST API backed by SQLite, allowing the registration of users and equipment, creating reservations, and tracking inventory. The application also includes filtered checkout reports and stock updates that keep the available quantity synchronized with active reservations and returns.

## Execution

1. Run: .\mvnw spring-boot:run
2. In a different terminal, navigate to .\frontend\
3. Run: npm start


## Tables and keys

### `departments`

| Column | Definition |
|---|---|
| `id` | Primary key; auto-incrementing integer |
| `name` | Required, unique text |
| `building` | Required text |

**Foreign keys:** None.

### `categories`

| Column | Definition |
|---|---|
| `id` | Primary key; auto-incrementing integer |
| `name` | Required, unique text |
| `department_id` | Required integer; foreign key to `departments.id` |

**Delete behavior:** Deleting a department cascades to its categories.

### `users`

| Column | Definition |
|---|---|
| `id` | Primary key; auto-incrementing integer |
| `name` | Required text |
| `email` | Required, unique text |
| `role` | Required text; allowed values: `STUDENT`, `RESEARCHER`, `FACULTY` |

**Foreign keys:** None.

### `equipment`

| Column | Definition |
|---|---|
| `id` | Primary key; auto-incrementing integer |
| `name` | Required text |
| `category_id` | Required integer; foreign key to `categories.id` |
| `serial_number` | Optional unique text |
| `total_stock` | Required integer; defaults to `1` |
| `available_stock` | Required integer; defaults to `0`; maintained as inventory is checked out and returned |

**Delete behavior:** Deleting a category cascades to its equipment.

### `reservations`

| Column | Definition |
|---|---|
| `id` | Primary key; auto-incrementing integer |
| `user_id` | Required integer; foreign key to `users.id` |
| `checkout_date` | Required date |
| `return_date` | Required date |
| `status` | Required text; defaults to `ACTIVE`; allowed values: `ACTIVE`, `RETURNED`, `OVERDUE` |
| `purpose` | Optional text |

**Delete behavior:** A user with reservations cannot be deleted (`ON DELETE RESTRICT`).

### `reservation_items`

Associative table connecting reservations to equipment. A reservation can include multiple equipment types, and an equipment item can appear in many reservations.

| Column | Definition |
|---|---|
| `reservation_id` | Required integer; part of the composite primary key and foreign key to `reservations.id` |
| `equipment_id` | Required integer; part of the composite primary key and foreign key to `equipment.id` |
| `quantity` | Required integer; must be greater than `0` |

**Primary key:** (`reservation_id`, `equipment_id`), preventing the same equipment from appearing twice on one reservation.

**Delete behavior:** Deleting a reservation cascades to its reservation items. Equipment referenced by a reservation item cannot be deleted.

## Relationship summary

- One department has many categories.
- One category has many equipment records.
- One user can have many reservations.
- Reservations and equipment have a many-to-many relationship implemented by `reservation_items`; the association stores each equipment quantity.

## Key constraints at a glance

| Table | Primary key | Foreign keys |
|---|---|---|
| `departments` | `id` | None |
| `categories` | `id` | `department_id` → `departments.id` |
| `users` | `id` | None |
| `equipment` | `id` | `category_id` → `categories.id` |
| `reservations` | `id` | `user_id` → `users.id` |
| `reservation_items` | (`reservation_id`, `equipment_id`) | `reservation_id` → `reservations.id`; `equipment_id` → `equipment.id` |

## Indexes

SQLite automatically creates indexes for primary keys and `UNIQUE` constraints. The application also creates these indexes at startup:

| Index | Columns | Queries supported |
|---|---|---|
| `idx_reservations_checkout_date` | `reservations(checkout_date)` | Checkout report date-range filtering and ordering by checkout date |
| `idx_reservations_user_checkout_date` | `reservations(user_id, checkout_date)` | Checkout report filtered by user, optionally combined with a checkout-date range |
| `idx_equipment_category_id` | `equipment(category_id)` | Checkout report category filtering and joins from categories to equipment |

The composite reservation index can also serve lookups on its leading `user_id` column alone. The `reservation_items` primary-key index on (`reservation_id`, `equipment_id`) supports reservation-item lookups and report joins by reservation.

## AI Disclosure:

I used Ai to assist with some minor tasks.
I primarily used Claude to help with the GUI of the system and create sample data for users and equipment.
