import React, { useState, useEffect } from 'react';

const API_BASE = 'http://localhost:8080/api';

export default function App() {
  const [activeTab, setActiveTab] = useState('crud');

  // Dynamic dropdown state (Point c)
  const [users, setUsers] = useState([]);
  const [equipmentList, setEquipmentList] = useState([]);
  const [categories, setCategories] = useState([]);

  // Requirement 1: CRUD State
  const [reservations, setReservations] = useState([]);
  const [userForm, setUserForm] = useState({ name: '', email: '', role: 'STUDENT' });
  const [equipmentForm, setEquipmentForm] = useState({
    name: '',
    categoryId: '',
    serialNumber: '',
    totalStock: 1,
  });
  const [userMessage, setUserMessage] = useState('');
  const [equipmentMessage, setEquipmentMessage] = useState('');
  const [reservationMessage, setReservationMessage] = useState('');
  const [editingReservationId, setEditingReservationId] = useState(null);
  const [editForm, setEditForm] = useState({ returnDate: '', purpose: '', items: [] });
  const [editMessage, setEditMessage] = useState('');
  const [form, setForm] = useState({
    userId: '',
    checkoutDate: '2026-11-10',
    returnDate: '2026-11-17',
    purpose: '',
    equipmentId: '',
    quantity: 1,
  });

  // Requirement 2: Report State
  const [filters, setFilters] = useState({ startDate: '', endDate: '', categoryId: '', userId: '' });
  const [reportData, setReportData] = useState({ records: [], totalRecords: 0, totalItemsCheckedOut: 0, averageDurationDays: 0 });

  const loadUsers = () => {
    fetch(`${API_BASE}/users`)
      .then(r => r.ok ? r.json() : [])
      .then(data => setUsers(Array.isArray(data) ? data : []))
      .catch(() => setUsers([]));
  };

  const loadEquipment = () => {
    fetch(`${API_BASE}/equipment`)
      .then(r => r.ok ? r.json() : [])
      .then(data => setEquipmentList(Array.isArray(data) ? data : []))
      .catch(() => setEquipmentList([]));
  };

  const loadCategories = () => {
    fetch(`${API_BASE}/categories`)
      .then(r => r.ok ? r.json() : [])
      .then(data => setCategories(Array.isArray(data) ? data : []))
      .catch(() => setCategories([]));
  };

  // Load dropdown data & reservation list on initial mount
  useEffect(() => {
    loadUsers();
    loadEquipment();
    loadCategories();
    loadReservations();
  }, []);

  const loadReservations = () => {
    fetch(`${API_BASE}/reservations`)
      .then(r => r.ok ? r.json() : [])
      .then(data => setReservations(Array.isArray(data) ? data : []))
      .catch(() => setReservations([]));
  };

  const handleCreateReservation = async (e) => {
    e.preventDefault();
    if (!form.userId || !form.equipmentId) {
      setReservationMessage('Please choose a user and equipment from the database-populated dropdowns.');
      return;
    }
    setReservationMessage('');
    const payload = {
      userId: parseInt(form.userId),
      checkoutDate: form.checkoutDate,
      returnDate: form.returnDate,
      purpose: form.purpose,
      status: 'ACTIVE',
      items: [{ equipmentId: parseInt(form.equipmentId), quantity: parseInt(form.quantity) }]
    };

    try {
      const response = await fetch(`${API_BASE}/reservations`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || 'Could not create checkout.');
      setReservationMessage('Checkout created.');
      loadReservations();
      loadEquipment();
      setForm({ ...form, purpose: '' });
    } catch (error) {
      setReservationMessage(error.message || 'Could not create checkout.');
    }
  };

  const handleCreateUser = async (e) => {
    e.preventDefault();
    setUserMessage('');
    try {
      const response = await fetch(`${API_BASE}/users`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(userForm),
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || 'Could not add user.');
      setUserMessage('User added. The reservation user list has been refreshed.');
      setUserForm({ name: '', email: '', role: 'STUDENT' });
      loadUsers();
    } catch (error) {
      setUserMessage(error.message || 'Could not add user.');
    }
  };

  const handleCreateEquipment = async (e) => {
    e.preventDefault();
    setEquipmentMessage('');
    try {
      const response = await fetch(`${API_BASE}/equipment`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          ...equipmentForm,
          categoryId: parseInt(equipmentForm.categoryId, 10),
          totalStock: parseInt(equipmentForm.totalStock, 10),
        }),
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || 'Could not add equipment.');
      setEquipmentMessage('Equipment added. The reservation equipment list has been refreshed.');
      setEquipmentForm({ name: '', categoryId: '', serialNumber: '', totalStock: 1 });
      loadEquipment();
    } catch (error) {
      setEquipmentMessage(error.message || 'Could not add equipment.');
    }
  };

  const handleUpdateStatus = async (id, currentStatus) => {
    const nextStatus = currentStatus === 'ACTIVE' ? 'RETURNED' : 'ACTIVE';
    setReservationMessage('');
    try {
      const response = await fetch(`${API_BASE}/reservations/${id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status: nextStatus })
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || 'Could not update checkout.');
      loadReservations();
      loadEquipment();
      setReservationMessage(nextStatus === 'RETURNED' ? 'Equipment returned.' : 'Checkout reactivated.');
    } catch (error) {
      setReservationMessage(error.message || 'Could not update checkout.');
    }
  };

  const startEditingReservation = (reservation) => {
    setEditingReservationId(reservation.id);
    setEditForm({
      returnDate: reservation.return_date,
      purpose: reservation.purpose || '',
      items: (reservation.items || []).map(item => ({
        equipmentId: item.equipment_id,
        equipmentName: item.equipment_name,
        quantity: item.quantity,
      })),
    });
    setEditMessage('');
    setReservationMessage('');
  };

  const handleSaveReservation = async (e) => {
    e.preventDefault();
    setEditMessage('');
    try {
      const response = await fetch(`${API_BASE}/reservations/${editingReservationId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          returnDate: editForm.returnDate,
          purpose: editForm.purpose,
          items: editForm.items.map(item => ({
            equipmentId: item.equipmentId,
            quantity: parseInt(item.quantity, 10),
          })),
        }),
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || 'Could not update reservation.');
      setEditingReservationId(null);
      setReservationMessage('Reservation updated.');
      loadReservations();
      loadEquipment();
    } catch (error) {
      setEditMessage(error.message || 'Could not update reservation.');
    }
  };

  const handleDelete = async (id) => {
    setReservationMessage('');
    try {
      const response = await fetch(`${API_BASE}/reservations/${id}`, { method: 'DELETE' });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || 'Could not delete checkout.');
      loadReservations();
      loadEquipment();
      setReservationMessage('Checkout deleted.');
    } catch (error) {
      setReservationMessage(error.message || 'Could not delete checkout.');
    }
  };

  const runReport = () => {
    const params = new URLSearchParams();
    if (filters.startDate) params.append('startDate', filters.startDate);
    if (filters.endDate) params.append('endDate', filters.endDate);
    if (filters.categoryId) params.append('categoryId', filters.categoryId);
    if (filters.userId) params.append('userId', filters.userId);

    fetch(`${API_BASE}/reports/checkouts?${params.toString()}`)
      .then(r => r.json())
      .then(setReportData);
  };

  return (
    <div className="container py-4">
      <header className="pb-3 mb-4 border-bottom d-flex justify-content-between align-items-center">
        <h3 className="text-dark">Lab Equipment Checkout System</h3>
      </header>

      {/* Navigation Tabs */}
      <ul className="nav nav-pills mb-4">
        <li className="nav-item">
          <button 
            className={`nav-link ${activeTab === 'crud' ? 'active' : ''}`} 
            onClick={() => setActiveTab('crud')}
          >
            Manage Reservations          </button>
        </li>
        <li className="nav-item">
          <button 
            className={`nav-link ${activeTab === 'report' ? 'active' : ''}`} 
            onClick={() => { setActiveTab('report'); runReport(); }}
          >
            Equipment Checkout Report
          </button>
        </li>
      </ul>

      {/* ================= Requirement 1 Tab ================= */}
      {activeTab === 'crud' && (
        <div>
          <div className="row mb-4">
            <div className="col-lg-6 mb-3 mb-lg-0">
              <div className="card shadow-sm h-100">
                <div className="card-header bg-info text-dark">Add User</div>
                <div className="card-body">
                  <form onSubmit={handleCreateUser}>
                    <div className="mb-3">
                      <label className="form-label" htmlFor="new-user-name">Name:</label>
                      <input
                        id="new-user-name"
                        className="form-control"
                        value={userForm.name}
                        onChange={e => setUserForm({ ...userForm, name: e.target.value })}
                        required
                      />
                    </div>
                    <div className="mb-3">
                      <label className="form-label" htmlFor="new-user-email">Email:</label>
                      <input
                        id="new-user-email"
                        type="email"
                        className="form-control"
                        value={userForm.email}
                        onChange={e => setUserForm({ ...userForm, email: e.target.value })}
                        required
                      />
                    </div>
                    <div className="mb-3">
                      <label className="form-label" htmlFor="new-user-role">Role:</label>
                      <select
                        id="new-user-role"
                        className="form-select"
                        value={userForm.role}
                        onChange={e => setUserForm({ ...userForm, role: e.target.value })}
                      >
                        <option value="STUDENT">Student</option>
                        <option value="RESEARCHER">Researcher</option>
                        <option value="FACULTY">Faculty</option>
                      </select>
                    </div>
                    {userMessage && <div className="alert alert-info py-2" role="status">{userMessage}</div>}
                    <button type="submit" className="btn btn-primary">Add User</button>
                  </form>
                </div>
              </div>
            </div>
            <div className="col-lg-6">
              <div className="card shadow-sm h-100">
                <div className="card-header bg-info text-dark">Add Equipment</div>
                <div className="card-body">
                  <form onSubmit={handleCreateEquipment}>
                    <div className="mb-3">
                      <label className="form-label" htmlFor="new-equipment-name">Name:</label>
                      <input
                        id="new-equipment-name"
                        className="form-control"
                        value={equipmentForm.name}
                        onChange={e => setEquipmentForm({ ...equipmentForm, name: e.target.value })}
                        required
                      />
                    </div>
                    <div className="mb-3">
                      <label className="form-label" htmlFor="new-equipment-category">Category:</label>
                      <select
                        id="new-equipment-category"
                        className="form-select"
                        value={equipmentForm.categoryId}
                        onChange={e => setEquipmentForm({ ...equipmentForm, categoryId: e.target.value })}
                        required
                      >
                        <option value="">Select Category...</option>
                        {categories.map(category => (
                          <option key={category.id} value={category.id}>{category.name}</option>
                        ))}
                      </select>
                    </div>
                    <div className="row mb-3">
                      <div className="col">
                        <label className="form-label" htmlFor="new-equipment-serial">Serial number (optional):</label>
                        <input
                          id="new-equipment-serial"
                          className="form-control"
                          value={equipmentForm.serialNumber}
                          onChange={e => setEquipmentForm({ ...equipmentForm, serialNumber: e.target.value })}
                        />
                      </div>
                      <div className="col">
                        <label className="form-label" htmlFor="new-equipment-stock">Total stock:</label>
                        <input
                          id="new-equipment-stock"
                          type="number"
                          min="1"
                          className="form-control"
                          value={equipmentForm.totalStock}
                          onChange={e => setEquipmentForm({ ...equipmentForm, totalStock: e.target.value })}
                          required
                        />
                      </div>
                    </div>
                    {equipmentMessage && <div className="alert alert-info py-2" role="status">{equipmentMessage}</div>}
                    <button type="submit" className="btn btn-primary">Add Equipment</button>
                  </form>
                </div>
              </div>
            </div>
          </div>
          <div className="row">
          <div className="col-lg-4 mb-4">
            <div className="card shadow-sm">
              <div className="card-header bg-primary text-white">Create Checkout Reservation</div>
              <div className="card-body">
                <form onSubmit={handleCreateReservation}>
                  <div className="mb-3">
                    <label className="form-label" htmlFor="reservation-user">User:</label>
                    <select 
                      id="reservation-user"
                      className="form-select" 
                      value={form.userId} 
                      onChange={e => setForm({...form, userId: e.target.value})}
                      required
                    >
                      <option value="">Select User...</option>
                      {Array.isArray(users) && users.map(u => (
                        <option key={u.id} value={u.id}>{u.name} ({u.role})</option>
                      ))}
                    </select>
                  </div>

                  <div className="mb-3">
                    <label className="form-label" htmlFor="reservation-equipment">Equipment:</label>
                    <select 
                      id="reservation-equipment"
                      className="form-select" 
                      value={form.equipmentId} 
                      onChange={e => setForm({...form, equipmentId: e.target.value})}
                      required
                    >
                      <option value="">Select Equipment...</option>
                      {Array.isArray(equipmentList) && equipmentList.map(eq => (
                        <option key={eq.id} value={eq.id}>
                          {eq.name} (Available: {eq.available_stock} / {eq.total_stock})
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="row mb-3">
                    <div className="col">
                      <label className="form-label" htmlFor="reservation-quantity">Qty:</label>
                      <input 
                        id="reservation-quantity"
                        type="number" 
                        min="1" 
                        className="form-control" 
                        value={form.quantity} 
                        onChange={e => setForm({...form, quantity: e.target.value})} 
                      />
                    </div>
                    <div className="col">
                      <label className="form-label">Checkout Date:</label>
                      <input 
                        type="date" 
                        className="form-control" 
                        value={form.checkoutDate} 
                        onChange={e => setForm({...form, checkoutDate: e.target.value})} 
                      />
                    </div>
                  </div>

                  <div className="mb-3">
                    <label className="form-label">Return Date:</label>
                    <input 
                      type="date" 
                      className="form-control" 
                      value={form.returnDate} 
                      onChange={e => setForm({...form, returnDate: e.target.value})} 
                    />
                  </div>

                  <div className="mb-3">
                    <label className="form-label">Purpose:</label>
                    <input 
                      type="text" 
                      className="form-control" 
                      placeholder="e.g. Senior Capstone Project"
                      value={form.purpose} 
                      onChange={e => setForm({...form, purpose: e.target.value})} 
                    />
                  </div>

                  <button type="submit" className="btn btn-success w-100">Add Reservation</button>
                  {reservationMessage && (
                    <div className="alert alert-info py-2 mt-3 mb-0" role="status">{reservationMessage}</div>
                  )}
                </form>
              </div>
            </div>
          </div>

          <div className="col-lg-8">
            <div className="card shadow-sm">
              <div className="card-header bg-dark text-white d-flex justify-content-between align-items-center">
                <span>Existing Reservations</span>
                <button className="btn btn-sm btn-outline-light" onClick={loadReservations}>Refresh</button>
              </div>
              <div className="card-body table-responsive p-0">
                <table className="table table-hover align-middle mb-0">
                  <thead className="table-light">
                    <tr>
                      <th>ID</th>
                      <th>Borrower</th>
                      <th>Dates</th>
                      <th>Items Checked Out</th>
                      <th>Status</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {reservations.map(r => (
                      <React.Fragment key={r.id}>
                      <tr key={`${r.id}-main`}>
                        <td><strong>#{r.id}</strong></td>
                        <td>{r.user_name}</td>
                        <td><small className="text-muted">{r.checkout_date} &rarr; {r.return_date}</small></td>
                        <td>
                          <span className="badge bg-info text-dark">{r.total_items} items</span>
                          <div className="small text-muted">
                            {(r.items || []).map(item => (
                              <div key={item.equipment_id}>
                                {item.equipment_name} x {item.quantity}
                              </div>
                            ))}
                          </div>
                        </td>
                        <td>
                          <span className={`badge ${r.status === 'ACTIVE' ? 'bg-warning text-dark' : 'bg-success'}`}>
                            {r.status}
                          </span>
                        </td>
                        <td>
                          {r.status !== 'RETURNED' && (
                            <button
                              className="btn btn-sm btn-outline-secondary me-2"
                              onClick={() => startEditingReservation(r)}
                            >
                              Edit
                            </button>
                          )}
                          {r.status !== 'RETURNED' && (
                            <button 
                              className="btn btn-sm btn-outline-primary me-2"
                              onClick={() => handleUpdateStatus(r.id, r.status)}
                            >
                              Return
                            </button>
                          )}
                          <button 
                            className="btn btn-sm btn-outline-danger"
                            onClick={() => handleDelete(r.id)}
                          >
                            Delete
                          </button>
                        </td>
                      </tr>
                    {editingReservationId === r.id && (
                      <tr key={`${r.id}-edit`}>
                        <td colSpan="6">
                          <form onSubmit={handleSaveReservation} className="border rounded p-3 bg-light">
                            <h6>Edit Reservation #{r.id}</h6>
                            <div className="row g-3">
                              <div className="col-md-4">
                                <label className="form-label" htmlFor={`edit-return-date-${r.id}`}>
                                  Return date:
                                </label>
                                <input
                                  id={`edit-return-date-${r.id}`}
                                  type="date"
                                  className="form-control"
                                  value={editForm.returnDate}
                                  onChange={event => setEditForm({ ...editForm, returnDate: event.target.value })}
                                  required
                                />
                              </div>
                              <div className="col-md-8">
                                <label className="form-label" htmlFor={`edit-purpose-${r.id}`}>Purpose:</label>
                                <input
                                  id={`edit-purpose-${r.id}`}
                                  className="form-control"
                                  value={editForm.purpose}
                                  onChange={event => setEditForm({ ...editForm, purpose: event.target.value })}
                                />
                              </div>
                              {editForm.items.map((item, index) => (
                                <div className="col-md-6" key={item.equipmentId}>
                                  <label
                                    className="form-label"
                                    htmlFor={`edit-quantity-${r.id}-${item.equipmentId}`}
                                  >
                                    {item.equipmentName} quantity:
                                  </label>
                                  <input
                                    id={`edit-quantity-${r.id}-${item.equipmentId}`}
                                    type="number"
                                    min="1"
                                    className="form-control"
                                    value={item.quantity}
                                    onChange={event => {
                                      const items = [...editForm.items];
                                      items[index] = { ...items[index], quantity: event.target.value };
                                      setEditForm({ ...editForm, items });
                                    }}
                                    required
                                  />
                                </div>
                              ))}
                            </div>
                            {editMessage && (
                              <div className="alert alert-danger py-2 mt-3 mb-0" role="alert">
                                {editMessage}
                              </div>
                            )}
                            <div className="mt-3">
                              <button type="submit" className="btn btn-primary me-2">Save changes</button>
                              <button
                                type="button"
                                className="btn btn-outline-secondary"
                                onClick={() => {
                                  setEditingReservationId(null);
                                  setEditMessage('');
                                }}
                              >
                                Cancel
                              </button>
                            </div>
                          </form>
                        </td>
                      </tr>
                    )}
                    </React.Fragment>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
          </div>
        </div>
      )}

      {/* ================= Requirement 2 Tab ================= */}
      {activeTab === 'report' && (
        <div>
          <div className="card shadow-sm mb-4">
            <div className="card-header bg-secondary text-white">Filter Report Data</div>
            <div className="card-body">
              <div className="row g-3 align-items-end">
                <div className="col-md-3">
                  <label className="form-label" htmlFor="report-category-filter">Category:</label>
                  <select 
                    id="report-category-filter"
                    className="form-select"
                    value={filters.categoryId}
                    onChange={e => setFilters({...filters, categoryId: e.target.value})}
                  >
                    <option value="">All Categories</option>
                    {Array.isArray(categories) && categories.map(c => (
                      <option key={c.id} value={c.id}>{c.name}</option>
                    ))}
                  </select>
                </div>
                <div className="col-md-3">
                  <label className="form-label" htmlFor="report-user-filter">User:</label>
                  <select
                    id="report-user-filter"
                    className="form-select"
                    value={filters.userId}
                    onChange={e => setFilters({...filters, userId: e.target.value})}
                  >
                    <option value="">All Users</option>
                    {Array.isArray(users) && users.map(u => (
                      <option key={u.id} value={u.id}>{u.name} ({u.role})</option>
                    ))}
                  </select>
                </div>
                <div className="col-md-2">
                  <label className="form-label" htmlFor="report-start-date">Checkout From:</label>
                  <input 
                    id="report-start-date"
                    type="date" 
                    className="form-control"
                    value={filters.startDate}
                    onChange={e => setFilters({...filters, startDate: e.target.value})}
                  />
                </div>
                <div className="col-md-2">
                  <label className="form-label" htmlFor="report-end-date">Checkout To:</label>
                  <input 
                    id="report-end-date"
                    type="date" 
                    className="form-control"
                    value={filters.endDate}
                    onChange={e => setFilters({...filters, endDate: e.target.value})}
                  />
                </div>
                <div className="col-md-2">
                  <button className="btn btn-primary w-100" onClick={runReport}>Generate Report</button>
                </div>
              </div>
            </div>
          </div>

          {/* Aggregates Dashboard */}
          <div className="row mb-4">
            <div className="col-md-4">
              <div className="card text-center bg-light">
                <div className="card-body">
                  <h6 className="text-muted">Matching Records</h6>
                  <h3>{reportData.totalRecords}</h3>
                </div>
              </div>
            </div>
            <div className="col-md-4">
              <div className="card text-center bg-light">
                <div className="card-body">
                  <h6 className="text-muted">Total Units Checked Out</h6>
                  <h3>{reportData.totalItemsCheckedOut}</h3>
                </div>
              </div>
            </div>
            <div className="col-md-4">
              <div className="card text-center bg-light">
                <div className="card-body">
                  <h6 className="text-muted">Average Duration (Days)</h6>
                  <h3>{reportData.averageDurationDays}</h3>
                </div>
              </div>
            </div>
          </div>

          {/* Report Records Table */}
          <div className="card shadow-sm">
            <div className="card-header bg-dark text-white">Report Results</div>
            <div className="card-body table-responsive p-0">
              <table className="table table-striped mb-0">
                <thead className="table-light">
                  <tr>
                    <th>Res #</th>
                    <th>Borrower</th>
                    <th>Item</th>
                    <th>Category</th>
                    <th>Quantity</th>
                    <th>Checkout Date</th>
                    <th>Duration</th>
                  </tr>
                </thead>
                <tbody>
                  {reportData.records.length > 0 ? (
                    reportData.records.map((rec, idx) => (
                      <tr key={idx}>
                        <td>#{rec.id}</td>
                        <td>{rec.user_name}</td>
                        <td>{rec.equipment_name}</td>
                        <td>{rec.category_name}</td>
                        <td>{rec.quantity}</td>
                        <td>{rec.checkout_date}</td>
                        <td>{rec.duration_days} days</td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan="7" className="text-center py-4 text-muted">No records match the filter criteria.</td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}