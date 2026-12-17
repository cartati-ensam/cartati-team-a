import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { SessionExpiredComponent } from './features/auth/session-expired/session-expired.component';
import { ToastHostComponent } from './shared/ui/toast-host/toast-host.component';

/** Root: routed page + global toasts + S-04 session-expired modal. */
@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, ToastHostComponent, SessionExpiredComponent],
  templateUrl: './app.component.html',
  styleUrl: './app.component.scss'
})
export class AppComponent {}
