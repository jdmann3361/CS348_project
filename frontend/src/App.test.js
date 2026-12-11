import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import App from './App';

const originalFetch = global.fetch;

afterEach(() => {
  if (originalFetch === undefined) {
    delete global.fetch;
  } else {
    global.fetch = originalFetch;
  }
});

test('filters the checkout report by user while retaining other filters', async () => {
  const users = [
    { id: 1, name: 'Alice Smith', role: 'STUDENT' },
    { id: 2, name: 'Bob Johnson', role: 'RESEARCHER' },
  ];
  const categories = [{ id: 3, name: 'Robotics & Sensors' }];
  global.fetch = jest.fn((url) => {
    if (url.endsWith('/users')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve(users) });
    }
    if (url.endsWith('/categories')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve(categories) });
    }
    if (url.endsWith('/equipment')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    if (url.endsWith('/reservations')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    return Promise.resolve({
      ok: true,
      json: () => Promise.resolve({
        records: [],
        totalRecords: 0,
        totalItemsCheckedOut: 0,
        averageDurationDays: 0,
      }),
    });
  });

  render(<App />);

  fireEvent.click(screen.getByRole('button', { name: 'Equipment Checkout Report' }));
  await screen.findByRole('option', { name: 'Bob Johnson (RESEARCHER)' });
  fireEvent.change(await screen.findByLabelText('User:'), { target: { value: '2' } });
  fireEvent.change(screen.getByLabelText('Category:'), { target: { value: '3' } });
  fireEvent.change(screen.getByLabelText('Checkout From:'), { target: { value: '2026-11-01' } });
  fireEvent.change(screen.getByLabelText('Checkout To:'), { target: { value: '2026-11-30' } });
  fireEvent.click(screen.getByRole('button', { name: 'Generate Report' }));

  await waitFor(() => {
    const reportUrls = global.fetch.mock.calls
      .map(([url]) => url)
      .filter(url => url.includes('/reports/checkouts?'));
    expect(reportUrls.length).toBeGreaterThan(0);
    const params = new URL(reportUrls[reportUrls.length - 1]).searchParams;
    expect(Object.fromEntries(params.entries())).toEqual({
      startDate: '2026-11-01',
      endDate: '2026-11-30',
      categoryId: '3',
      userId: '2',
    });
  });
});

test('creates users and equipment and refreshes the database-backed lists', async () => {
  let users = [];
  let equipment = [];
  const categories = [{ id: 4, name: 'Robotics & Sensors' }];
  global.fetch = jest.fn((url, options = {}) => {
    if (url.endsWith('/users')) {
      if (options.method === 'POST') {
        users = [...users, { id: 7, name: 'New Borrower', role: 'STUDENT' }];
        return Promise.resolve({ ok: true, json: () => Promise.resolve({ message: 'User created' }) });
      }
      return Promise.resolve({ ok: true, json: () => Promise.resolve(users) });
    }
    if (url.endsWith('/equipment')) {
      if (options.method === 'POST') {
        equipment = [...equipment, { id: 8, name: 'New Sensor', total_stock: 2, available_stock: 2 }];
        return Promise.resolve({ ok: true, json: () => Promise.resolve({ message: 'Equipment created' }) });
      }
      return Promise.resolve({ ok: true, json: () => Promise.resolve(equipment) });
    }
    if (url.endsWith('/categories')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve(categories) });
    }
    if (url.endsWith('/reservations')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    return Promise.resolve({
      ok: true,
      json: () => Promise.resolve({ records: [], totalRecords: 0, totalItemsCheckedOut: 0, averageDurationDays: 0 }),
    });
  });

  render(<App />);

  fireEvent.change(screen.getByLabelText('Name:', { selector: '#new-user-name' }), {
    target: { value: 'New Borrower' },
  });
  fireEvent.change(screen.getByLabelText('Email:'), { target: { value: 'new@example.com' } });
  fireEvent.click(screen.getByRole('button', { name: 'Add User' }));
  expect(await screen.findByText(/User added/)).toBeInTheDocument();

  fireEvent.change(screen.getByLabelText('Name:', { selector: '#new-equipment-name' }), {
    target: { value: 'New Sensor' },
  });
  fireEvent.change(screen.getByLabelText('Category:'), { target: { value: '4' } });
  fireEvent.change(screen.getByLabelText('Serial number (optional):'), { target: { value: 'SENSOR-008' } });
  fireEvent.change(screen.getByLabelText('Total stock:'), { target: { value: '2' } });
  fireEvent.click(screen.getByRole('button', { name: 'Add Equipment' }));
  expect(await screen.findByText(/Equipment added/)).toBeInTheDocument();

  await screen.findByRole('option', { name: 'New Borrower (STUDENT)' });
  await screen.findByRole('option', { name: 'New Sensor (Available: 2 / 2)' });
  expect(global.fetch).toHaveBeenCalledWith(
    'http://localhost:8080/api/equipment',
    expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({
        name: 'New Sensor',
        categoryId: 4,
        serialNumber: 'SENSOR-008',
        totalStock: 2,
      }),
    })
  );
});

test('shows an insufficient-stock error and preserves the checkout form', async () => {
  const users = [{ id: 1, name: 'Alice Smith', role: 'STUDENT' }];
  const equipment = [{
    id: 9,
    name: 'Limited Sensor',
    total_stock: 2,
    available_stock: 1,
  }];
  global.fetch = jest.fn((url, options = {}) => {
    if (url.endsWith('/users')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve(users) });
    }
    if (url.endsWith('/equipment')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve(equipment) });
    }
    if (url.endsWith('/categories')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    if (url.endsWith('/reservations') && options.method === 'POST') {
      return Promise.resolve({
        ok: false,
        status: 409,
        json: () => Promise.resolve({ error: 'Insufficient available stock for equipment 9' }),
      });
    }
    if (url.endsWith('/reservations')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    return Promise.resolve({
      ok: false,
      status: 409,
      json: () => Promise.resolve({ error: 'Insufficient available stock for equipment 9' }),
    });
  });

  render(<App />);
  await screen.findByRole('option', { name: 'Alice Smith (STUDENT)' });
  await screen.findByRole('option', { name: 'Limited Sensor (Available: 1 / 2)' });
  fireEvent.change(await screen.findByLabelText('User:'), {
    target: { value: '1' },
  });
  fireEvent.change(screen.getByLabelText('Equipment:'), {
    target: { value: '9' },
  });
  fireEvent.change(screen.getByLabelText('Qty:'), { target: { value: '2' } });
  fireEvent.click(screen.getByRole('button', { name: 'Add Reservation' }));

  expect(await screen.findByRole('status')).toHaveTextContent(
    'Insufficient available stock for equipment 9'
  );
  expect(screen.getByLabelText('Qty:')).toHaveValue(2);
  expect(screen.getByRole('option', { name: 'Limited Sensor (Available: 1 / 2)' })).toBeInTheDocument();
});

test('returns an active reservation and hides the return action once returned', async () => {
  let reservationStatus = 'ACTIVE';
  global.fetch = jest.fn((url, options = {}) => {
    if (url.endsWith('/users') || url.endsWith('/equipment') || url.endsWith('/categories')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    if (url.endsWith('/reservations') && options.method !== 'PUT') {
      return Promise.resolve({
        ok: true,
        json: () => Promise.resolve([{
          id: 21,
          user_name: 'Alice Smith',
          checkout_date: '2026-11-10',
          return_date: '2026-11-17',
          status: reservationStatus,
          total_items: 1,
        }]),
      });
    }
    if (url.endsWith('/reservations/21') && options.method === 'PUT') {
      reservationStatus = 'RETURNED';
      return Promise.resolve({ ok: true, json: () => Promise.resolve({ message: 'Reservation updated' }) });
    }
    return Promise.resolve({ ok: true, json: () => Promise.resolve({}) });
  });

  render(<App />);

  const returnButton = await screen.findByRole('button', { name: 'Return' });
  fireEvent.click(returnButton);

  await waitFor(() => {
    expect(screen.queryByRole('button', { name: 'Return' })).not.toBeInTheDocument();
  });
  expect(screen.queryByRole('button', { name: 'Toggle Status' })).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Delete' })).toBeInTheDocument();
});

test('edits an active reservation and displays its equipment names', async () => {
  let reservation = {
    id: 31,
    user_name: 'Alice Smith',
    checkout_date: '2026-11-10',
    return_date: '2026-11-17',
    purpose: 'Initial purpose',
    status: 'ACTIVE',
    total_items: 2,
    items: [{ equipment_id: 8, equipment_name: 'USB-C Docking Station', quantity: 2 }],
  };
  global.fetch = jest.fn((url, options = {}) => {
    if (url.endsWith('/users') || url.endsWith('/equipment') || url.endsWith('/categories')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([]) });
    }
    if (url.endsWith('/reservations/31') && options.method === 'PUT') {
      const update = JSON.parse(options.body);
      reservation = {
        ...reservation,
        ...update,
        items: update.items.map(item => ({
          equipment_id: item.equipmentId,
          equipment_name: 'USB-C Docking Station',
          quantity: item.quantity,
        })),
      };
      return Promise.resolve({ ok: true, json: () => Promise.resolve({ message: 'Reservation updated' }) });
    }
    if (url.endsWith('/reservations')) {
      return Promise.resolve({ ok: true, json: () => Promise.resolve([reservation]) });
    }
    return Promise.resolve({ ok: true, json: () => Promise.resolve({}) });
  });

  render(<App />);

  expect(await screen.findByText('USB-C Docking Station x 2')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
  fireEvent.change(screen.getByLabelText('Return date:'), { target: { value: '2026-11-24' } });
  fireEvent.change(screen.getByLabelText('Purpose:'), { target: { value: 'Updated purpose' } });
  fireEvent.change(screen.getByLabelText('USB-C Docking Station quantity:'), { target: { value: '3' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

  await waitFor(() => {
    expect(global.fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/reservations/31',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({
          returnDate: '2026-11-24',
          purpose: 'Updated purpose',
          items: [{ equipmentId: 8, quantity: 3 }],
        }),
      })
    );
  });
  expect(await screen.findByText('Reservation updated.')).toBeInTheDocument();
});
