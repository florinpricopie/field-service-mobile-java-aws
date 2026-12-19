import type { Db } from 'mongodb';

export async function createApplicationIndexes(db: Db): Promise<void> {
  const users = db.collection('users');
  const workOrders = db.collection('workOrders');

  await users.createIndex({ email: 1 }, { unique: true });
  await users.createIndex({ companyId: 1, role: 1, displayName: 1, _id: 1 });
  await workOrders.createIndex({ technicianId: 1, scheduledStartAt: 1, _id: 1 });
  await workOrders.createIndex({ status: 1, receivedAt: 1, _id: 1 });
  await workOrders.createIndex({ companyId: 1, scheduledStartAt: 1, _id: 1 });
}
