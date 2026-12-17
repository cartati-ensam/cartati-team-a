import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';

/** X-SideMer: dark pill sidebar of the merchant back-office + the routed page. */
@Component({
  selector: 'app-merchant-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './merchant-shell.component.html',
  styleUrl: './merchant-shell.component.scss'
})
export class MerchantShellComponent {
  protected readonly auth = inject(AuthService);
}
