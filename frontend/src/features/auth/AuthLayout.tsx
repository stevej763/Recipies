import type { FormEventHandler, ReactNode } from 'react';
import plainPlate from '../../assets/plain-plate.svg';
import './AuthPage.css';

export function AuthLayout(props: { title: string; onSubmit: FormEventHandler; children: ReactNode }) {
  return (
    <main className="auth-page">
      <form className="auth-form" onSubmit={props.onSubmit} noValidate>
        <img className="auth-picture" src={plainPlate} alt="" />
        <h1 className="auth-title">{props.title}</h1>
        {props.children}
      </form>
    </main>
  );
}
