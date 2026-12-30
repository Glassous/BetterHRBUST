// The previous client defaulted to “在籍”; only a fresh evidence marker is authoritative.
export function verifiedProfileStatus(profile) {
  return profile?.statusKnown === true && typeof profile.status === 'string'
    ? profile.status.trim()
    : '';
}

export function profileStatusFields(profile) {
  const status = verifiedProfileStatus(profile);
  return { status, statusKnown: status !== '' };
}
