import React from 'react';

import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';

import type { Matiere } from './dashboardTypes';
import { MatiereCreateWizard, type MatiereCreatePayload } from './MatiereCreateWizard';
import { EntityDeleteButton } from '@/components/dashboard/EntityCrudActions';

type MatieresSectionProps = {
  matieres: Matiere[];
  onCreateMatiere: (payload: MatiereCreatePayload) => Promise<void>;
  readOnly?: boolean;
  /** Admins only: shows a delete control on each subject. */
  onDeleteMatiere?: (id: string) => void | Promise<void>;
};

export const MatieresSection: React.FC<MatieresSectionProps> = ({
  matieres,
  onCreateMatiere,
  readOnly = false,
  onDeleteMatiere,
}) => {
  return (
    <section className='space-y-5'>
      {!readOnly && (
        <Card>
          <CardHeader className='pb-3'>
            <CardTitle className='text-base'>Créer une matière</CardTitle>
            <CardDescription className='text-xs'>
              Parcours guidé en 2 étapes — nom puis validation.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <MatiereCreateWizard onSubmit={onCreateMatiere} />
          </CardContent>
        </Card>
      )}

      <Card>
        <CardHeader>
          <CardTitle className='text-sm font-medium'>Matières ({matieres.length})</CardTitle>
        </CardHeader>
        <CardContent className='space-y-2 text-xs'>
          {readOnly ? (
            <p className='text-muted-foreground'>
              Seuls l’administrateur et le personnel de direction de l’établissement peuvent ajouter des matières.
            </p>
          ) : null}
          {matieres.length === 0 ? (
            <p className='text-muted-foreground'>Aucune matière. Ajoutez-en une pour créer des cours.</p>
          ) : (
            <div className='flex flex-wrap gap-2'>
              {matieres.map((m) => (
                <span
                  key={m.id}
                  className='inline-flex items-center gap-1 rounded-full border border-border/80 py-1 pl-3 pr-1 text-sm font-medium'
                >
                  {m.name}
                  {onDeleteMatiere ? (
                    <EntityDeleteButton
                      compact
                      label={`Supprimer la matière « ${m.name} »`}
                      confirmMessage={`Supprimer la matière « ${m.name} » ?\n\nLes cours qui l’utilisent sont conservés, sans matière.`}
                      onDelete={() => onDeleteMatiere(m.id)}
                    />
                  ) : (
                    <span className='pr-2' />
                  )}
                </span>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </section>
  );
};
