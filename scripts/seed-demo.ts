import { MongoClient, ObjectId, type Db } from 'mongodb';
import { hashPassword } from './passwords.ts';

const demoCompanies = {
  northline: { id: '300000000000000000000001', name: 'Northline Service' },
  southbank: { id: '300000000000000000000002', name: 'Southbank Service' },
} as const;

const demoTechnicians = {
  alex: {
    id: '100000000000000000000001',
    email: 'alex@field-service.test',
    password: 'alex-field-demo',
    displayName: 'Alex Demo',
    role: 'technician',
    companyId: demoCompanies.northline.id,
  },
  mara: {
    id: '100000000000000000000002',
    email: 'mara@field-service.test',
    password: 'mara-field-demo',
    displayName: 'Mara Demo',
    role: 'technician',
    companyId: demoCompanies.southbank.id,
  },
  sam: {
    id: '100000000000000000000005',
    email: 'sam@field-service.test',
    password: 'sam-field-demo',
    displayName: 'Sam Demo',
    role: 'technician',
    companyId: demoCompanies.northline.id,
  },
} as const;

const demoManagers = {
  jamie: {
    id: '100000000000000000000003',
    email: 'jamie@field-service.test',
    password: 'jamie-field-demo',
    displayName: 'Jamie Demo',
    role: 'manager',
    companyId: demoCompanies.northline.id,
  },
  casey: {
    id: '100000000000000000000004',
    email: 'casey@field-service.test',
    password: 'casey-field-demo',
    displayName: 'Casey Demo',
    role: 'manager',
    companyId: demoCompanies.southbank.id,
  },
} as const;

const demoOrders = [
  {
    id: '200000000000000000000001',
    technicianId: demoTechnicians.alex.id,
    title: 'Leak under the sink',
    address: '12 Tulip Street, Demo City',
    description: 'Check the seal on the trap and the connections beneath the sink.',
    previousDetails: {
      title: 'Scurgere sub chiuvetă',
      address: 'Strada Lalelelor 12, Orașul Demo',
      description: 'Verifică etanșarea sifonului și a racordurilor de sub chiuvetă.',
    },
    hour: 9,
  },
  {
    id: '200000000000000000000002',
    technicianId: demoTechnicians.alex.id,
    title: 'Dripping tap',
    address: '4 Linden Lane, Demo City',
    description: 'Inspect the tap mechanism in the utility bathroom.',
    previousDetails: {
      title: 'Robinet care picură',
      address: 'Aleea Teiului 4, Orașul Demo',
      description: 'Verifică mecanismul robinetului din baia de serviciu.',
    },
    hour: 13,
  },
  {
    id: '200000000000000000000003',
    technicianId: demoTechnicians.mara.id,
    title: 'Low shower pressure',
    address: '7 Acacia Street, Demo City',
    description: 'Check the shower flow and inspect the filter.',
    previousDetails: {
      title: 'Presiune scăzută la duș',
      address: 'Strada Salcâmului 7, Orașul Demo',
      description: 'Verifică debitul la duș și starea filtrului.',
    },
    hour: 10,
  },
];

const demoRequests = [
  {
    id: '200000000000000000000011',
    title: 'Outdoor tap leaking',
    address: '18 Birch Road, Demo City',
    description: 'Inspect the garden tap and check for leaks at the valve and connection.',
    hour: 11,
  },
  {
    id: '200000000000000000000012',
    title: 'Slow kitchen drain',
    address: '6 Fern Lane, Demo City',
    description: 'Check the sink trap and clear the blockage if one is found.',
    hour: 14,
  },
  {
    id: '200000000000000000000013',
    title: 'Radiator cold upstairs',
    address: '27 Linden Lane, Demo City',
    description: 'Inspect the radiator valve and check whether the upstairs radiator needs bleeding.',
    hour: 16,
  },
];

function scheduledVisit(day: Date, hour: number) {
  const scheduledStartAt = new Date(day);
  scheduledStartAt.setUTCDate(scheduledStartAt.getUTCDate() + 1);
  scheduledStartAt.setUTCHours(hour, 0, 0, 0);
  const scheduledEndAt = new Date(scheduledStartAt.getTime() + 60 * 60 * 1_000);
  return { scheduledStartAt, scheduledEndAt };
}

async function seedDemoData(db: Db) {
  const users = db.collection('users');
  const workOrders = db.collection('workOrders');
  const companies = db.collection('companies');
  await Promise.all([
    users.createIndex({ email: 1 }, { unique: true }),
    users.createIndex({ companyId: 1, role: 1, displayName: 1, _id: 1 }),
    workOrders.createIndex({ technicianId: 1, scheduledStartAt: 1, _id: 1 }),
    workOrders.createIndex({ status: 1, receivedAt: 1, _id: 1 }),
    workOrders.createIndex({ companyId: 1, scheduledStartAt: 1, _id: 1 }),
  ]);

  for (const { id, name } of Object.values(demoCompanies)) {
    await companies.updateOne({ _id: new ObjectId(id) }, { $setOnInsert: { name } }, { upsert: true });
  }

  for (const { id, email, password, displayName, role, companyId } of [...Object.values(demoTechnicians), ...Object.values(demoManagers)]) {
    const userId = new ObjectId(id);
    const companyKey = new ObjectId(companyId);
    await users.updateOne({ _id: userId }, {
      $setOnInsert: { email, displayName, role, companyId: companyKey, passwordHash: await hashPassword(password) },
    }, { upsert: true });

    if (role === 'technician') {
      await users.updateOne(
        { _id: userId, email, companyId: null, $or: [{ role }, { role: { $exists: false } }] },
        { $set: { role, companyId: companyKey } },
      );
    }
  }

  const assignedAt = new Date();
  for (const { id, technicianId, hour, previousDetails, ...details } of demoOrders) {
    const orderId = new ObjectId(id);
    const ownerId = new ObjectId(technicianId);
    const technician = await users.findOne({ _id: ownerId, role: 'technician' }, { projection: { companyId: 1 } });
    const companyKey = technician?.companyId ?? null;

    await workOrders.updateOne({ _id: orderId }, {
      $setOnInsert: {
        ...details, technicianId: ownerId, companyId: companyKey, status: 'assigned',
        ...scheduledVisit(assignedAt, hour), startedAt: null, report: null,
        history: [{ status: 'assigned', at: assignedAt, actorId: null }],
      },
    }, { upsert: true });

    await workOrders.updateOne({ _id: orderId, technicianId: ownerId, ...previousDetails }, {
      $set: details,
    });
    if (companyKey) {
      await workOrders.updateOne({ _id: orderId, technicianId: ownerId, companyId: null }, {
        $set: { companyId: companyKey },
      });
    }
  }

  for (const [index, { id, hour, ...details }] of demoRequests.entries()) {
    await workOrders.updateOne({ _id: new ObjectId(id) }, {
      $setOnInsert: {
        ...details, status: 'available', companyId: null, technicianId: null,
        receivedAt: new Date(assignedAt.getTime() - (demoRequests.length - index) * 60_000),
        ...scheduledVisit(assignedAt, hour), startedAt: null, report: null, history: [],
      },
    }, { upsert: true });
  }
}

const mongo = new MongoClient(
  process.env.MONGODB_URI ?? 'mongodb://127.0.0.1:27018/field_service_mobile',
  { serverSelectionTimeoutMS: 2_000 },
);

try {
  await mongo.connect();
  await seedDemoData(mongo.db());
  console.log('Demo companies, accounts, requests and work orders are ready.');
} finally {
  await mongo.close();
}
