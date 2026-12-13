import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

@Component({
  selector: 'app-area-placeholder',
  standalone: true,
  template: `
    <div class="placeholder">
      <h1>{{ title }}</h1>
      <p>Espace réservé à l'équipe A (P2) — route lazy-loaded prête.</p>
    </div>
  `,
  styles: [`
    .placeholder {
      background: #fff;
      border: 1px dashed #cbd5e1;
      border-radius: 12px;
      padding: 2rem;
      text-align: center;
      color: #475569;
    }
    h1 { margin: 0 0 0.5rem; color: #0f172a; }
  `]
})
export class AreaPlaceholderComponent {
  private readonly route = inject(ActivatedRoute);
  protected readonly title = this.route.snapshot.data['title'] ?? 'Espace P2';
}
