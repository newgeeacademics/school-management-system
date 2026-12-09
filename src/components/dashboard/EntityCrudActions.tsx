import type React from 'react';

import { Button } from '@/components/ui/button';
import { cn } from '@/lib/utils';
import { Pencil, Trash2 } from 'lucide-react';

type EntityCrudActionsProps = {
  onEdit: () => void;
  onDelete: () => void;
  editing?: boolean;
  onCancel?: () => void;
  onSave?: () => void;
  saveLabel?: string;
};

export function EntityCrudActions({
  onEdit,
  onDelete,
  editing = false,
  onCancel,
  onSave,
  saveLabel = 'Enregistrer',
}: EntityCrudActionsProps) {
  if (editing) {
    return (
      <div className='mt-2 flex flex-wrap gap-1'>
        <Button type='button' size='sm' onClick={onSave}>
          {saveLabel}
        </Button>
        <Button type='button' size='sm' variant='outline' onClick={onCancel}>
          Annuler
        </Button>
      </div>
    );
  }

  return (
    <div className='mt-2 flex flex-wrap gap-1'>
      <Button type='button' size='sm' variant='outline' className='h-7 gap-1 px-2 text-[11px]' onClick={onEdit}>
        <Pencil className='h-3 w-3' />
        Modifier
      </Button>
      <EntityDeleteButton onDelete={onDelete} />
    </div>
  );
}

type EntityDeleteButtonProps = {
  onDelete: () => void | Promise<void>;
  /** Asked with window.confirm first; the deletion runs only if accepted. */
  confirmMessage?: string;
  /** Icon only (chips, table cells); `label` then names the button for screen readers. */
  compact?: boolean;
  label?: string;
  className?: string;
};

/** The console's delete button ("Supprimer", in the destructive colour). */
export function EntityDeleteButton({
  onDelete,
  confirmMessage,
  compact = false,
  label = 'Supprimer',
  className,
}: EntityDeleteButtonProps) {
  const handleClick = (event: React.MouseEvent) => {
    event.stopPropagation();
    if (confirmMessage && !window.confirm(confirmMessage)) return;
    void Promise.resolve(onDelete());
  };

  if (compact) {
    return (
      <Button
        type='button'
        size='sm'
        variant='ghost'
        className={cn('h-6 w-6 shrink-0 p-0 text-destructive hover:text-destructive', className)}
        onClick={handleClick}
        aria-label={label}
        title={label}
      >
        <Trash2 className='h-3 w-3' />
      </Button>
    );
  }

  return (
    <Button
      type='button'
      size='sm'
      variant='ghost'
      className={cn('h-7 gap-1 px-2 text-[11px] text-destructive hover:text-destructive', className)}
      onClick={handleClick}
    >
      <Trash2 className='h-3 w-3' />
      Supprimer
    </Button>
  );
}

export const NONE_SELECT_VALUE = '__none__';
