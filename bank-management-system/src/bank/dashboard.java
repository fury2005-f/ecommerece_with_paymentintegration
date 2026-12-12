package bank;
import java.awt.BorderLayout;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JOptionPane;
import javax.swing.table.DefaultTableModel;

public class dashboard extends javax.swing.JInternalFrame {
    public dashboard() {
        initComponents();
        load();
    }

    Connection con1;

    @SuppressWarnings("unchecked")
    private void initComponents() {
        setTitle("Accounts Dashboard");
        setClosable(true);
        setResizable(true);
        setIconifiable(true);
        setMaximizable(true);
        setSize(700, 400);

        jLabel1 = new javax.swing.JLabel();
        jButton1 = new javax.swing.JButton();
        jButton2 = new javax.swing.JButton();
        jScrollPane1 = new javax.swing.JScrollPane();
        model = new DefaultTableModel(
            new Object[] { "Account No", "Customer ID", "Customer Name", "Account Type", "Balance", "Branch", "City", "Phone" }, 0) {
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        jTable1 = new javax.swing.JTable(model);
        jScrollPane1.setViewportView(jTable1);

        jLabel1.setFont(new java.awt.Font("Tahoma", 1, 14));
        jLabel1.setText("Accounts: 0");

        jButton1.setText("Refresh");
        jButton1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jButton1ActionPerformed(evt);
            }
        });

        jButton2.setText("Close");
        jButton2.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jButton2ActionPerformed(evt);
            }
        });

        javax.swing.JPanel top = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT));
        top.add(jLabel1);

        javax.swing.JPanel bottom = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT));
        bottom.add(jButton1);
        bottom.add(jButton2);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(top, BorderLayout.NORTH);
        getContentPane().add(jScrollPane1, BorderLayout.CENTER);
        getContentPane().add(bottom, BorderLayout.SOUTH);
    }

    public void load() {
        try {
            Class.forName("com.mysql.jdbc.Driver");
            // Password set to the value provided by user
            con1 = DriverManager.getConnection("jdbc:mysql://localhost:3000/bank", "root", "");
            Statement s = con1.createStatement();
            ResultSet rs = s.executeQuery(
                "SELECT a.account_id, a.customer_id, c.customer_name, a.account_type, a.balance, c.branch, c.city, c.phone "
                + "FROM account a LEFT JOIN customer c ON a.customer_id = c.customer_id "
                + "ORDER BY a.id DESC");

            model.setRowCount(0);
            int count = 0;
            while (rs.next()) {
                model.addRow(new Object[] {
                    rs.getString("account_id"),
                    rs.getString("customer_id"),
                    rs.getString("customer_name"),
                    rs.getString("account_type"),
                    rs.getString("balance"),
                    rs.getString("branch"),
                    rs.getString("city"),
                    rs.getString("phone")
                });
                count++;
            }
            jLabel1.setText("Accounts: " + count);
        } catch (ClassNotFoundException ex) {
            Logger.getLogger(dashboard.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(null, "Database driver not found");
        } catch (SQLException ex) {
            Logger.getLogger(dashboard.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(null, "Database error: " + ex.getMessage());
        }
    }

    private void jButton1ActionPerformed(java.awt.event.ActionEvent evt) {
        load();
    }

    private void jButton2ActionPerformed(java.awt.event.ActionEvent evt) {
        this.dispose();
    }

    private javax.swing.JButton jButton1;
    private javax.swing.JButton jButton2;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JTable jTable1;
    private DefaultTableModel model;
}
