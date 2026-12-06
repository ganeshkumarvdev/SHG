import { Component, OnDestroy, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Api, problem } from '../core/api';

@Component({
  imports: [MatDialogModule],
  template: `
    <h2 mat-dialog-title>{{ data.name }}</h2>
    <mat-dialog-content>
      @if (error()) {
        <p role="alert" class="error">{{ error() }}</p>
      } @else if (!url()) {
        <p role="status">Loading private evidence…</p>
      } @else if (pdf()) {
        <iframe
          [src]="safe()"
          title="Payment evidence PDF"
          sandbox="allow-same-origin"
          style="width:100%;height:65vh;border:0"
        ></iframe>
      } @else {
        <img
          [src]="url()"
          alt="Uploaded payment evidence"
          style="display:block;max-width:100%;max-height:65vh;margin:auto"
        />
      }</mat-dialog-content
    ><mat-dialog-actions align="end"><button mat-dialog-close>Close</button></mat-dialog-actions>
  `,
})
export class ProofViewer implements OnDestroy {
  data = inject<{ path: string; name: string }>(MAT_DIALOG_DATA);
  private api = inject(Api);
  private sanitizer = inject(DomSanitizer);
  url = signal('');
  safe = signal<SafeResourceUrl | null>(null);
  pdf = signal(false);
  error = signal('');
  private closed = false;
  constructor() {
    void this.load();
  }
  async load() {
    try {
      const blob = await this.api.blob(this.data.path);
      if (this.closed) return;
      if (!['application/pdf', 'image/png', 'image/jpeg'].includes(blob.type))
        throw new Error('This file type cannot be previewed.');
      const url = URL.createObjectURL(blob);
      this.url.set(url);
      this.pdf.set(blob.type === 'application/pdf');
      this.safe.set(this.sanitizer.bypassSecurityTrustResourceUrl(url));
    } catch (error) {
      if (!this.closed) this.error.set(problem(error));
    }
  }
  ngOnDestroy() {
    this.closed = true;
    if (this.url()) URL.revokeObjectURL(this.url());
  }
}
