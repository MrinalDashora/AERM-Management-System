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
  xs: 'w-6 h-6 min-w-[24px] min-h-[24px] text-[10px] rounded-full',
  sm: 'w-9 h-9 min-w-[36px] min-h-[36px] text-xs rounded-full',
  md: 'w-11 h-11 min-w-[44px] min-h-[44px] text-sm rounded-2xl',
  lg: 'w-14 h-14 min-w-[56px] min-h-[56px] text-base rounded-2xl',
  xl: 'w-20 h-20 min-w-[80px] min-h-[80px] text-xl rounded-3xl',
};

const DOT_CLASSES: Record<NonNullable<MemberAvatarProps['size']>, string> = {
  xs: 'w-2.5 h-2.5 border',
  sm: 'w-3 h-3 border-2',
  md: 'w-3.5 h-3.5 border-2',
  lg: 'w-3.5 h-3.5 border-2',
  xl: 'w-4 h-4 border-2',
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
  const initials =
    displayName
      .split(/\s+/)
      .filter(Boolean)
      .map((p) => p[0])
      .join('')
      .slice(0, 2)
      .toUpperCase() || 'AE';

  return (
    <div
      className={`relative inline-flex shrink-0 aspect-square ${SIZE_CLASSES[size]} ${className}`}
    >
      <div className="w-full h-full rounded-[inherit] overflow-hidden border border-[var(--border)] bg-[var(--bg-subtle)] flex items-center justify-center">
        {src ? (
          <img
            src={src}
            alt={displayName}
            loading="lazy"
            className="w-full h-full object-cover object-top block"
          />
        ) : (
          <div className="w-full h-full bg-[var(--primary-soft)] text-[var(--primary)] font-bold flex items-center justify-center select-none leading-none">
            {initials}
          </div>
        )}
      </div>
      {onLeave && (
        <span
          title="Currently on Approved Leave"
          className={`absolute -bottom-0.5 -right-0.5 rounded-full bg-[var(--warning)] border-[var(--bg-surface)] ${DOT_CLASSES[size]}`}
        />
      )}
    </div>
  );
};
