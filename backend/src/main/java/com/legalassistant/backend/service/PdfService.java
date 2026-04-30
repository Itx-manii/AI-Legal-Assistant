package com.legalassistant.backend.service;

import com.legalassistant.backend.entity.ChatMessage;
import com.legalassistant.backend.entity.ChatSession;
import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import com.lowagie.text.pdf.draw.LineSeparator;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class PdfService {

    public byte[] generateChatHistoryPdf(ChatSession session) {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new FooterEvent());
            document.open();
            
            // --- Branding / Header ---
            Font titleFont = new Font(Font.HELVETICA, 20, Font.BOLD, new java.awt.Color(15, 23, 42)); // Slate-900
            Paragraph brand = new Paragraph("AI Legal Assistant", titleFont);
            brand.setSpacingAfter(5);
            document.add(brand);

            // --- Official Info ---
            Font infoFont = new Font(Font.HELVETICA, 10, Font.NORMAL, new java.awt.Color(71, 85, 105)); // Slate-600
            String dateStr = session.getCreatedAt() != null 
                    ? session.getCreatedAt().format(DateTimeFormatter.ofPattern("MMMM dd, yyyy")) 
                    : LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMMM dd, yyyy"));
            
            Paragraph infoPara = new Paragraph("Official Chat History | " + dateStr, infoFont);
            infoPara.setSpacingAfter(10);
            document.add(infoPara);

            // --- Horizontal Line ---
            LineSeparator line = new LineSeparator(1f, 100, new java.awt.Color(148, 163, 184), Element.ALIGN_LEFT, -2); // Darker line (Slate-400)
            document.add(line);
            
            // Add extra space after line
            Paragraph spacer = new Paragraph(" ");
            spacer.setSpacingAfter(20);
            document.add(spacer);

            // --- Messages ---
            List<ChatMessage> messages = session.getMessages();
            if (messages != null) {
                for (ChatMessage msg : messages) {
                    boolean isUser = "USER".equalsIgnoreCase(msg.getRole());
                    
                    // Container Table
                    PdfPTable table = new PdfPTable(1);
                    table.setWidthPercentage(75);
                    table.setHorizontalAlignment(isUser ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
                    table.setSpacingBefore(12);

                    // Message Cell
                    PdfPCell cell = new PdfPCell();
                    cell.setPadding(12);
                    cell.setPaddingBottom(14);
                    cell.setBorder(Rectangle.NO_BORDER);
                    
                    // Define colors for the rounded event
                    java.awt.Color bg;
                    java.awt.Color border;
                    float bWidth;
                    
                    boolean isLawyer = "lawyer".equalsIgnoreCase(msg.getMode());
                    if (isUser) {
                        bg = new java.awt.Color(15, 23, 42);
                        border = null;
                        bWidth = 0;
                    } else if (isLawyer) {
                        bg = new java.awt.Color(224, 242, 254); // Sky-100 (More visible)
                        border = new java.awt.Color(186, 230, 253); // Sky-200
                        bWidth = 0.5f;
                    } else {
                        bg = new java.awt.Color(226, 232, 240); // Slate-200 (More visible)
                        border = new java.awt.Color(203, 213, 225); // Slate-300
                        bWidth = 0.5f;
                    }

                    // Apply Rounded Corners Event
                    cell.setCellEvent(new RoundedCornerEvent(bg, border, bWidth));

                    // Content
                    java.awt.Color textColor = isUser ? java.awt.Color.WHITE : new java.awt.Color(30, 41, 59);
                    Font contentFont = new Font(Font.HELVETICA, 10, Font.NORMAL, textColor);
                    
                    // Role Label (Small, subtle)
                    java.awt.Color labelColor = isUser ? new java.awt.Color(148, 163, 184) : new java.awt.Color(15, 23, 42); // Slate-900 Dark for both AI modes
                    Font roleFont = new Font(Font.HELVETICA, 8, Font.BOLD, labelColor);
                    
                    String modeLabel = (msg.getMode() != null && !isUser) 
                            ? " (" + msg.getMode().toUpperCase() + " MODE)" 
                            : "";
                    String roleLabel = isUser ? "YOU" : "AI LEGAL ASSISTANT" + modeLabel;
                    
                    Paragraph rolePara = new Paragraph(roleLabel, roleFont);
                    rolePara.setSpacingAfter(4);
                    cell.addElement(rolePara);

                    Paragraph contentPara = new Paragraph();
                    processBoldText(contentPara, msg.getContent(), contentFont);
                    cell.addElement(contentPara);

                    table.addCell(cell);
                    document.add(table);

                    // Timestamp (Outside the bubble)
                    Font timeFont = new Font(Font.HELVETICA, 7, Font.NORMAL, new java.awt.Color(148, 163, 184));
                    String timeStr = msg.getTimestamp() != null ? msg.getTimestamp().format(DateTimeFormatter.ofPattern("HH:mm")) : "";
                    Paragraph timePara = new Paragraph(timeStr, timeFont);
                    timePara.setAlignment(isUser ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
                    timePara.setIndentationLeft(isUser ? 0 : 15);
                    timePara.setIndentationRight(isUser ? 15 : 0);
                    timePara.setSpacingAfter(10);
                    document.add(timePara);
                }
            }

            document.close();
        } catch (DocumentException e) {
            e.printStackTrace();
        }

        return out.toByteArray();
    }

    // Helper class for Footer in iText 2.x
    private static class FooterEvent extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            Font footerFont = new Font(Font.HELVETICA, 8, Font.NORMAL, new java.awt.Color(148, 163, 184));
            
            String text = "AI Legal Assistant | Page " + writer.getPageNumber();
            Phrase footer = new Phrase(text, footerFont);
            
            ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                    footer,
                    (document.right() + document.left()) / 2,
                    document.bottom() - 20, 0);
        }
    }

    // Helper class for Rounded Corners in iText 2.x
    private static class RoundedCornerEvent implements PdfPCellEvent {
        private java.awt.Color backgroundColor;
        private java.awt.Color borderColor;
        private float borderWidth;

        public RoundedCornerEvent(java.awt.Color bg, java.awt.Color border, float width) {
            this.backgroundColor = bg;
            this.borderColor = border;
            this.borderWidth = width;
        }

        @Override
        public void cellLayout(PdfPCell cell, Rectangle position, PdfContentByte[] canvases) {
            PdfContentByte cb = canvases[PdfPTable.BACKGROUNDCANVAS];
            cb.saveState();
            
            float x = position.getLeft();
            float y = position.getBottom();
            float w = position.getWidth();
            float h = position.getHeight();
            float r = 10f; // Corner radius

            cb.roundRectangle(x, y, w, h, r);
            
            if (backgroundColor != null) {
                cb.setColorFill(backgroundColor);
                cb.fill();
            }
            
            if (borderColor != null && borderWidth > 0) {
                cb.setLineWidth(borderWidth);
                cb.setColorStroke(borderColor);
                cb.stroke();
            }
            
            cb.restoreState();
        }
    }

    private void processBoldText(Paragraph paragraph, String text, Font normalFont) {
        if (text == null) return;
        
        Font boldFont = new Font(normalFont.getFamily(), normalFont.getSize(), Font.BOLD);
        // Split by ** but keep them in the logic to toggle bold
        // A simpler way: split and alternate
        String[] parts = text.split("\\*\\*");
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 1) {
                // This part was between ** and **
                paragraph.add(new Chunk(parts[i], boldFont));
            } else {
                // Regular text
                paragraph.add(new Chunk(parts[i], normalFont));
            }
        }
    }
}
