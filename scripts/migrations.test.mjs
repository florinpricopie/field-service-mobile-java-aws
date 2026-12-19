import assert from 'node:assert/strict';
import { execFile } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import test, { after } from 'node:test';
import { fileURLToPath } from 'node:url';
import { MongoClient, MongoServerError, ObjectId } from 'mongodb';

const serverUri = process.env.TEST_MONGO_URI ?? 'mongodb://127.0.0.1:27018/field_service_migration_test';
const mongo = new MongoClient(serverUri, { serverSelectionTimeoutMS: 2_000 });
const migrationScript = fileURLToPath(new URL('./migrate-db.ts', import.meta.url));
const seedScript = fileURLToPath(new URL('./seed-demo.ts', import.meta.url));

// These are the definitions shipped by the previous seed.
const legacyIndexes = {
  users: [
    { name: 'email_1', key: { email: 1 }, unique: true },
    { name: 'companyId_1_role_1_displayName_1__id_1', key: { companyId: 1, role: 1, displayName: 1, _id: 1 } },
  ],
  workOrders: [
    { name: 'technicianId_1_scheduledStartAt_1__id_1', key: { technicianId: 1, scheduledStartAt: 1, _id: 1 } },
    { name: 'status_1_receivedAt_1__id_1', key: { status: 1, receivedAt: 1, _id: 1 } },
    { name: 'companyId_1_scheduledStartAt_1__id_1', key: { companyId: 1, scheduledStartAt: 1, _id: 1 } },
  ],
};

after(() => mongo.close());

function temporaryDatabase(context) {
  const name = `migration_test_${randomUUID().replaceAll('-', '')}`;
  const db = mongo.db(name);
  context.after(() => db.dropDatabase());
  return db;
}

function uriFor(db) {
  const [, authority, query] = serverUri.match(/^(mongodb(?:\+srv)?:\/\/[^/?#]+)(?:\/[^?#]*)?(\?[^#]*)?$/);
  return `${authority}/${db.databaseName}${query ?? ''}`;
}

function runScript(script, uri) {
  const env = { ...process.env };
  delete env.MONGODB_URI;
  if (uri !== undefined) {
    env.MONGODB_URI = uri;
  }
  return new Promise(resolve => {
    execFile(process.execPath, [script], { env, timeout: 30_000 }, (error, stdout, stderr) => {
      resolve({ code: error ? error.code : 0, stdout: stdout.trim(), stderr: stderr.trim() });
    });
  });
}

function documents(db, collection) {
  return db.collection(collection).find().sort({ _id: 1 }).toArray();
}

async function assertApplicationIndexes(db) {
  for (const [collection, expected] of Object.entries(legacyIndexes)) {
    const actual = await db.collection(collection).listIndexes().toArray();
    assert.equal(actual.length, expected.length + 1);
    assert.deepEqual(actual.find(({ name }) => name === '_id_')?.key, { _id: 1 });
    for (const { name, key, unique } of expected) {
      const index = actual.find(index => index.name === name);
      assert.ok(index, name);
      assert.deepEqual(Object.entries(index.key), Object.entries(key));
      assert.equal(index.unique, unique);
    }
  }
}

async function assertVersionOne(db) {
  const history = await documents(db, 'schemaMigrations');
  assert.equal(history.length, 1);
  assert.equal(history[0]._id, 1);
  assert.equal(history[0].name, 'application-indexes');
  assert.ok(history[0].appliedAt instanceof Date);
  return history;
}

async function insertCompletedOrder(db, technician, details = {}) {
  const startedAt = new Date('2026-01-01T10:00:00Z');
  const completedAt = new Date('2026-01-01T10:30:00Z');
  const order = {
    _id: new ObjectId(), title: 'Repaired tap', address: '1 Test Street', description: 'Replace the washer.',
    technicianId: technician._id, companyId: null, status: 'completed',
    scheduledStartAt: startedAt, scheduledEndAt: new Date('2026-01-01T11:00:00Z'), startedAt,
    history: [
      { status: 'assigned', at: new Date('2026-01-01T09:00:00Z'), actorId: null },
      { status: 'in_progress', at: startedAt, actorId: technician._id },
      { status: 'completed', at: completedAt, actorId: technician._id },
    ],
    report: { note: 'Replaced the washer', completedAt, photoKey: 'reports/saved.jpg' },
    ...details,
  };
  await db.collection('workOrders').insertOne(order);
  return order;
}

test('the CLI requires an explicit URI naming a database and redacts rejected URLs', async () => {
  const usage = 'Set MONGODB_URI to a MongoDB URI with a database name.';
  const rejected = [
    await runScript(migrationScript),
    await runScript(migrationScript, 'mongodb://example:private-fixture@127.0.0.1:27018/?authSource=admin'),
  ];
  for (const result of rejected) {
    assert.deepEqual(result, { code: 1, stdout: '', stderr: usage });
  }
});

test('the standalone CLI initializes an empty database without demo records and reruns cleanly', async context => {
  const db = temporaryDatabase(context);
  const uri = uriFor(db);
  assert.deepEqual(await runScript(migrationScript, uri), {
    code: 0, stdout: 'Applied MongoDB migrations: 1.', stderr: '',
  });
  await assertApplicationIndexes(db);
  assert.deepEqual(await documents(db, 'users'), []);
  assert.deepEqual(await documents(db, 'workOrders'), []);
  const collections = await db.listCollections({}, { nameOnly: true }).toArray();
  assert.deepEqual(collections.map(({ name }) => name).sort(), ['schemaMigrations', 'users', 'workOrders']);
  const history = await assertVersionOne(db);

  assert.deepEqual(await runScript(migrationScript, uri), {
    code: 0, stdout: 'MongoDB migrations are up to date.', stderr: '',
  });
  await assertApplicationIndexes(db);
  assert.deepEqual(await documents(db, 'schemaMigrations'), history);

  const users = db.collection('users');
  await users.insertOne({ email: 'unique@example.test' });
  await assert.rejects(users.insertOne({ email: 'unique@example.test' }),
    error => error instanceof MongoServerError && error.code === 11000);
});

test('an existing seeded database upgrades and reruns with its account and saved work intact', async context => {
  const db = temporaryDatabase(context);
  const account = {
    _id: new ObjectId('100000000000000000000001'), email: 'alex@field-service.test',
    displayName: 'Alex Demo', role: 'technician', passwordHash: 'existing-hash',
  };
  await db.collection('users').insertOne(account);
  const order = await insertCompletedOrder(db, account, {
    _id: new ObjectId('200000000000000000000001'),
  });
  for (const [collection, indexes] of Object.entries(legacyIndexes)) {
    for (const { key, unique } of indexes) {
      await db.collection(collection).createIndex(key, unique ? { unique } : {});
    }
  }

  const uri = uriFor(db);
  assert.equal((await runScript(migrationScript, uri)).code, 0);
  const history = await assertVersionOne(db);
  assert.equal((await runScript(migrationScript, uri)).code, 0);
  await assertApplicationIndexes(db);
  assert.deepEqual(await documents(db, 'users'), [account]);
  assert.deepEqual(await documents(db, 'workOrders'), [order]);
  assert.deepEqual(await documents(db, 'schemaMigrations'), history);
});

test('duplicate emails fail the migration and abort seed before any demo writes', async context => {
  const db = temporaryDatabase(context);
  const email = 'duplicate-private@example.test';
  await db.collection('users').insertMany([{ email }, { email }]);
  const users = await documents(db, 'users');

  const expected = {
    code: 1, stdout: '', stderr: 'MongoDB migration 1 (application-indexes) failed (MongoDB error 11000).',
  };
  assert.deepEqual(await runScript(migrationScript, uriFor(db)), expected);
  assert.deepEqual(await runScript(seedScript, uriFor(db)), expected);
  assert.deepEqual(await documents(db, 'schemaMigrations'), []);
  assert.deepEqual(await documents(db, 'users'), users);
  const collections = await db.listCollections({}, { nameOnly: true }).toArray();
  assert.deepEqual(collections.map(({ name }) => name), ['users']);
});

test('a version recorded under a different name fails without changing the migration history', async context => {
  const db = temporaryDatabase(context);
  const recorded = { _id: 1, name: 'different-indexes', appliedAt: new Date('2026-01-01T00:00:00Z') };
  await db.collection('schemaMigrations').insertOne(recorded);

  assert.deepEqual(await runScript(migrationScript, uriFor(db)), {
    code: 1, stdout: '', stderr: 'MongoDB migration 1 (application-indexes) conflicts with the recorded migration name.',
  });
  assert.deepEqual(await documents(db, 'schemaMigrations'), [recorded]);
  const collections = await db.listCollections({}, { nameOnly: true }).toArray();
  assert.deepEqual(collections.map(({ name }) => name), ['schemaMigrations']);
});

test('a late index conflict leaves the migration pending and rerun finishes after repair', async context => {
  const db = temporaryDatabase(context);
  const orders = db.collection('workOrders');
  const conflictingName = 'companyId_1_scheduledStartAt_1__id_1';
  await orders.createIndex({ companyId: 1 }, { name: conflictingName });
  const order = await insertCompletedOrder(db, { _id: new ObjectId() });

  const failure = await runScript(migrationScript, uriFor(db));
  assert.equal(failure.code, 1);
  assert.equal(failure.stdout, '');
  assert.match(failure.stderr, /^MongoDB migration 1 \(application-indexes\) failed \(MongoDB error (85|86)\)\.$/);
  assert.deepEqual(await documents(db, 'schemaMigrations'), []);
  assert.ok((await db.collection('users').listIndexes().toArray()).some(index => index.name === 'email_1' && index.unique));
  const indexes = await orders.listIndexes().toArray();
  for (const { name } of legacyIndexes.workOrders.slice(0, 2)) {
    assert.ok(indexes.some(index => index.name === name));
  }
  assert.deepEqual(await orders.findOne({ _id: order._id }), order);

  await orders.dropIndex(conflictingName);
  assert.equal((await runScript(migrationScript, uriFor(db))).code, 0);
  await assertApplicationIndexes(db);
  await assertVersionOne(db);
  assert.deepEqual(await orders.findOne({ _id: order._id }), order);
});

test('direct seed invocation applies migrations and preserves saved demo progress on rerun', async context => {
  const db = temporaryDatabase(context);
  const account = {
    _id: new ObjectId('100000000000000000000001'), email: 'alex@field-service.test',
    displayName: 'Alex Demo', passwordHash: 'existing-demo-hash',
  };
  await db.collection('users').insertOne(account);
  const order = await insertCompletedOrder(db, account, {
    _id: new ObjectId('200000000000000000000001'),
    title: 'Scurgere sub chiuvetă',
    address: 'Strada Lalelelor 12, Orașul Demo',
    description: 'Verifică etanșarea sifonului și a racordurilor de sub chiuvetă.',
  });
  const uri = uriFor(db);
  assert.equal((await runScript(seedScript, uri)).code, 0);
  await assertApplicationIndexes(db);
  const history = await assertVersionOne(db);
  const users = await documents(db, 'users');
  const orders = await documents(db, 'workOrders');
  const companies = await documents(db, 'companies');
  const companyId = new ObjectId('300000000000000000000001');
  assert.equal(users.length, 5);
  assert.equal(orders.length, 6);
  assert.equal(companies.length, 2);
  assert.deepEqual(users[0], { ...account, role: 'technician', companyId });
  assert.deepEqual(orders[0], {
    ...order, companyId, title: 'Leak under the sink', address: '12 Tulip Street, Demo City',
    description: 'Check the seal on the trap and the connections beneath the sink.',
  });

  assert.equal((await runScript(seedScript, uri)).code, 0);
  assert.deepEqual(await documents(db, 'users'), users);
  assert.deepEqual(await documents(db, 'workOrders'), orders);
  assert.deepEqual(await documents(db, 'companies'), companies);
  assert.deepEqual(await documents(db, 'schemaMigrations'), history);
});
