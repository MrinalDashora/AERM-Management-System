import React from 'react';
import { memberPhotoSrc, type WorkspaceMembership } from '../types/aerm';

interface MemberAvatarProps {
  member?: Pick<WorkspaceMembership, 'displayName' | 'photoBase64'> | null;
  name?: string;
  photoBase64?: string | null;
  size?: 'xs' | 'sm' | 'md' | 'lg' | 'xl';
  onLeave?: boolean;
  className?: string;
}

const SIZE_CLASSES: Record<NonNullable<MemberAvatarProps['size']>, string> = {
  xs: 'w-7 h-7 text-[10px] rounded-full',
  sm: 'w-9 h-9 text-xs rounded-full',
  md: 'w-11 h-11 text-sm rounded-2xl',
  lg: 'w-14 h-14 text-base rounded-2xl',
  xl: 'w-20 h-20 text-xl rounded-3xl',
};

export const MemberAvatar: React.FC<MemberAvatarProps> = ({
  member,
  name,
  photoBase64,
  size = 'md',
  onLeave = false,
  className = '',
}) => {
  const displayName = member?.displayName || name || 'Member';
  const src = memberPhotoSrc(photoBase64 ?? member?.photoBase64);
  const initials = displayName
    .split(/\s+/)
    .filter(Boolean)
    .map((p) => p[0])
    .join('')
    .slice(0, 2)
    .toUpperCase() || 'AE';

  return (
    <div className={`relative inline-flex shrink-0 ${className}`}>
      {src ? (
        <img
          src={src}
          alt={displayName}
          className={`${SIZE_CLASSES[size]} object-cover border border-[var(--border)] bg-[var(--bg-subtle)]`}
        />
      ) : (
        <div
          className={`${SIZE_CLASSES[size]} bg-[var(--primary-soft)] text-[var(--primary)] font-bold flex items-center justify-center border border-[var(--primary)]/20 select-none`}
        >
          {initials}
        </div>
      )}
      {onLeave && (
        <span
          title="Currently on Approved Leave"
          className="absolute -bottom-0.5 -right-0.5 w-3.5 h-3.5 rounded-full bg-[var(--warning)] border-2 border-[var(--bg-surface)]"
        />
      )}
    </div>
  );
};
