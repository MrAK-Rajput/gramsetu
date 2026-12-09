import type { Metadata } from "next";
import React from "react";
import { AuthProvider } from "@/lib/auth-context";
import "./globals.css";

export const metadata: Metadata = {
  title: "GramSetu Panchayat Admin Console",
  description: "Multi-tenant civic grievance, notice & RAG corpus governance console",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body>
        <AuthProvider>{children}</AuthProvider>
      </body>
    </html>
  );
}
