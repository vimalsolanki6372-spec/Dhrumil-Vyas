import { BackupSnapshot, DriveBackupFile } from './types';

const BACKUP_FOLDER_NAME = 'StitchLedger Backups';

export async function findOrCreateBackupFolder(accessToken: string): Promise<string> {
  const query = `name = '${BACKUP_FOLDER_NAME}' and mimeType = 'application/vnd.google-apps.folder' and trashed = false`;
  const searchRes = await fetch(
    `https://www.googleapis.com/drive/v3/files?q=${encodeURIComponent(query)}&fields=files(id,name)&spaces=drive`,
    {
      headers: { Authorization: `Bearer ${accessToken}` },
    }
  );
  if (!searchRes.ok) {
    const text = await searchRes.text();
    throw new Error(`Drive lookup failed (${searchRes.status}): ${text}`);
  }
  const searchJson = (await searchRes.json()) as { files?: { id: string }[] };
  const existingId = searchJson.files?.[0]?.id;
  if (existingId) return existingId;

  const createRes = await fetch('https://www.googleapis.com/drive/v3/files?fields=id', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      name: BACKUP_FOLDER_NAME,
      mimeType: 'application/vnd.google-apps.folder',
    }),
  });
  if (!createRes.ok) {
    const text = await createRes.text();
    throw new Error(`Could not create backup folder (${createRes.status}): ${text}`);
  }
  const created = (await createRes.json()) as { id?: string };
  if (!created.id) throw new Error('Drive folder creation returned no ID.');
  return created.id;
}

export async function listDriveBackups(accessToken: string): Promise<DriveBackupFile[]> {
  const folderId = await findOrCreateBackupFolder(accessToken);
  const query = `'${folderId}' in parents and trashed = false and mimeType = 'application/json'`;
  const url = `https://www.googleapis.com/drive/v3/files?q=${encodeURIComponent(
    query
  )}&orderBy=modifiedTime%20desc&pageSize=20&fields=files(id,name,modifiedTime,size)`;
  const res = await fetch(url, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) {
    const text = await res.text();
    throw new Error(`Failed to list Drive backups (${res.status}): ${text}`);
  }
  const data = (await res.json()) as { files?: DriveBackupFile[] };
  return data.files ?? [];
}

export async function uploadDriveBackup(
  accessToken: string,
  fileName: string,
  snapshot: BackupSnapshot
): Promise<DriveBackupFile> {
  const folderId = await findOrCreateBackupFolder(accessToken);
  const metadata = {
    name: fileName,
    mimeType: 'application/json',
    parents: [folderId],
  };

  const boundary = '-------stitchledger_boundary_314159';
  const body =
    `--${boundary}\r\n` +
    `Content-Type: application/json; charset=UTF-8\r\n\r\n` +
    `${JSON.stringify(metadata)}\r\n` +
    `--${boundary}\r\n` +
    `Content-Type: application/json; charset=UTF-8\r\n\r\n` +
    `${JSON.stringify(snapshot, null, 2)}\r\n` +
    `--${boundary}--`;

  const res = await fetch(
    'https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime,size',
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': `multipart/related; boundary=${boundary}`,
      },
      body,
    }
  );
  if (!res.ok) {
    const text = await res.text();
    throw new Error(`Google Drive upload failed (${res.status}): ${text}`);
  }
  return (await res.json()) as DriveBackupFile;
}

export async function downloadDriveBackup(
  accessToken: string,
  fileId: string
): Promise<BackupSnapshot> {
  const res = await fetch(`https://www.googleapis.com/drive/v3/files/${fileId}?alt=media`, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) {
    const text = await res.text();
    throw new Error(`Google Drive download failed (${res.status}): ${text}`);
  }
  const snapshot = (await res.json()) as BackupSnapshot;
  if (!snapshot?.workshop?.id || !Array.isArray(snapshot.workers)) {
    throw new Error('Selected file is not a valid StitchLedger backup snapshot.');
  }
  return snapshot;
}
